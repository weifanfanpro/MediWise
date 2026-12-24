package com.mediwise.agent.service;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.dto.KnowledgeDocVO;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 依尼药品知识库：状态探测、结构化入库、文档列表、批量从药品库导入。
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final AgentProperties agentProperties;
    private final AgentPromptProperties promptProperties;
    private final QdrantProbeService qdrantProbeService;
    private final MedicineLibraryService medicineLibraryService;
    /** RAG 关闭时 VectorStore 不存在，用 ObjectProvider 避免强依赖。 */
    private final ObjectProvider<VectorStore> vectorStoreProvider;

    public KnowledgeStatusVO status() {
        AgentProperties.Embedding emb = agentProperties.getEmbedding();
        QdrantProbeService.ProbeResult probe = qdrantProbeService.probe();
        return KnowledgeStatusVO.builder()
                .agentName(agentProperties.getName())
                .agentEnabled(agentProperties.isEnabled())
                .ragEnabled(agentProperties.getRag().isEnabled())
                .collectionName(agentProperties.getRag().getCollectionName())
                .embeddingDimensions(emb.getDimensions())
                .embeddingModel(emb.getModel())
                .embeddingConfigured(StringUtils.hasText(emb.getApiKey())
                        && StringUtils.hasText(emb.getBaseUrl()))
                .qdrantReachable(probe.reachable())
                .qdrantVersion(probe.version())
                .qdrantMessage(probe.message())
                .collections(probe.collections())
                .build();
    }

    public Map<String, Object> ingestText(KnowledgeIngestRequest request) {
        ensureAgentEnabled();
        if (!StringUtils.hasText(request.getApprovalNumber())) {
            throw new BizException(APPROVAL_NUMBER_REQUIRED);
        }
        // 勾选「同时写药品库」且未指定关联时，先落药品库再入库
        maybeSyncMedicineLibrary(request);
        normalizeRequest(request);
        String body = buildIngestBody(request);
        if (!StringUtils.hasText(body)) {
            throw new BizException(KB_DOC_CONTENT_REQUIRED);
        }

        VectorStore vectorStore = requireVectorStore();

        String docId = StringUtils.hasText(request.getDocId())
                ? request.getDocId()
                : UUID.randomUUID().toString().replace("-", "");
        // 整药一条向量：禁忌/注意事项等与适应症同文档，避免切分后检索漏段
        Document doc = new Document(body, buildMetadata(request, docId));
        vectorStore.add(List.of(doc));

        if (request.getLibraryId() != null) {
            medicineLibraryService.markKnowledgeBase(request.getLibraryId(), true);
        }

        String display = displayName(request);
        log.info("依尼知识库入库：docId={}, drug={}, libraryId={}（整文档不切分）",
                docId, display, request.getLibraryId());
        Map<String, Object> result = new HashMap<>();
        result.put("docId", docId);
        result.put("chunkCount", 1);
        result.put("collection", agentProperties.getRag().getCollectionName());
        result.put("displayName", display);
        if (request.getLibraryId() != null) {
            result.put("libraryId", request.getLibraryId());
            result.put("libraryMarkedInKb", true);
        }
        return result;
    }

    /**
     * 按药品库主键批量写入知识库；已 in_kb 的默认跳过。
     */
    public Map<String, Object> ingestFromLibraryIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(IMPORT_MEDICINES_REQUIRED);
        }
        ensureAgentEnabled();
        int ok = 0;
        int skip = 0;
        List<String> errors = new ArrayList<>();
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            try {
                MedicineLibrary lib = medicineLibraryService.getById(id);
                if ("in_kb".equals(lib.getStatus())) {
                    skip++;
                    continue;
                }
                KnowledgeIngestRequest req = fromLibrary(lib);
                req.setSource("library_batch");
                ingestText(req);
                ok++;
            } catch (Exception e) {
                errors.add("ID " + id + ": " + e.getMessage());
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("success", ok);
        result.put("skipped", skip);
        result.put("failed", errors.size());
        result.put("errors", errors);
        return result;
    }

    /**
     * 从 Qdrant 拉取全部点并按 doc_id 聚合为文档列表（管理端展示用）。
     */
    public List<KnowledgeDocVO> listDocuments() {
        ensureAgentEnabled();
        if (!agentProperties.getRag().isEnabled()) {
            throw new BizException(RAG_LIST_DISABLED);
        }
        String collection = agentProperties.getRag().getCollectionName();
        Map<String, Agg> byDoc = new LinkedHashMap<>();
        Object offset = null;
        int guard = 0;
        while (guard++ < 200) {
            JSONObject page = scrollPoints(collection, offset, 100);
            JSONArray points = page.getJSONArray("points");
            if (points == null || points.isEmpty()) {
                break;
            }
            for (int i = 0; i < points.size(); i++) {
                JSONObject point = points.getJSONObject(i);
                if (point == null) {
                    continue;
                }
                JSONObject payload = point.getJSONObject("payload");
                if (payload == null) {
                    payload = new JSONObject();
                }
                String docId = payload.getStr("doc_id");
                if (!StringUtils.hasText(docId)) {
                    // 旧数据无 doc_id：用药名+批准文号兜底分组
                    docId = "legacy:" + nullToEmpty(payload.getStr("drug_name"))
                            + "|" + nullToEmpty(payload.getStr("approval_number"))
                            + "|" + point.get("id");
                }
                Agg agg = byDoc.computeIfAbsent(docId, k -> new Agg());
                agg.chunkCount++;
                if (!StringUtils.hasText(agg.tradeName)) {
                    agg.tradeName = payload.getStr("trade_name");
                }
                if (!StringUtils.hasText(agg.genericName)) {
                    agg.genericName = payload.getStr("generic_name");
                }
                if (!StringUtils.hasText(agg.drugName)) {
                    agg.drugName = payload.getStr("drug_name");
                }
                if (!StringUtils.hasText(agg.approvalNumber)) {
                    agg.approvalNumber = payload.getStr("approval_number");
                }
                if (!StringUtils.hasText(agg.source)) {
                    agg.source = payload.getStr("source");
                }
                if (agg.libraryId == null && payload.get("library_id") != null) {
                    try {
                        agg.libraryId = Long.valueOf(String.valueOf(payload.get("library_id")));
                    } catch (NumberFormatException ignored) {
                        // ignore
                    }
                }
            }
            offset = page.get("next_page_offset");
            if (offset == null || JSONUtil.isNull(offset)) {
                break;
            }
        }

        List<KnowledgeDocVO> list = new ArrayList<>();
        for (Map.Entry<String, Agg> e : byDoc.entrySet()) {
            Agg a = e.getValue();
            String display = StringUtils.hasText(a.tradeName) ? a.tradeName
                    : (StringUtils.hasText(a.genericName) ? a.genericName
                    : (StringUtils.hasText(a.drugName) ? a.drugName : e.getKey()));
            list.add(KnowledgeDocVO.builder()
                    .docId(e.getKey())
                    .displayName(display)
                    .tradeName(a.tradeName)
                    .genericName(a.genericName)
                    .approvalNumber(a.approvalNumber)
                    .libraryId(a.libraryId)
                    .chunkCount(a.chunkCount)
                    .source(a.source)
                    .build());
        }
        return list;
    }

    /**
     * 按 doc_id 删除知识库文档（去掉全部切分段）；若关联药品库则回退为未进库。
     * <p>legacy 文档 ID 形如 {@code legacy:药名|文号|pointId}，按点 ID 删除。</p>
     */
    public Map<String, Object> deleteDocument(String docId) {
        ensureAgentEnabled();
        if (!agentProperties.getRag().isEnabled()) {
            throw new BizException(RAG_DELETE_DISABLED);
        }
        if (!StringUtils.hasText(docId)) {
            throw new BizException(DOC_ID_REQUIRED);
        }
        String collection = agentProperties.getRag().getCollectionName();
        Long libraryId = null;
        int deleted;

        if (docId.startsWith("legacy:")) {
            // 兜底分组：末段为 Qdrant point id
            int sep = docId.lastIndexOf('|');
            if (sep < 0 || sep >= docId.length() - 1) {
                throw new BizException(OLD_DOC_ID_INVALID);
            }
            String pointId = docId.substring(sep + 1);
            libraryId = findLibraryIdByPointId(collection, pointId);
            deleted = deletePointsByIds(collection, List.of(parsePointId(pointId)));
        } else {
            libraryId = findLibraryIdByDocId(collection, docId);
            deleted = deletePointsByDocId(collection, docId);
        }

        if (deleted <= 0) {
            throw new BizException(DOC_NOT_FOUND);
        }
        if (libraryId != null) {
            try {
                medicineLibraryService.markKnowledgeBase(libraryId, false);
            } catch (Exception e) {
                log.warn("知识库删除后回退药品库标记失败 libraryId={}: {}", libraryId, e.getMessage());
            }
        }
        log.info("依尼知识库删除：docId={}, points≈{}, libraryId={}", docId, deleted, libraryId);
        Map<String, Object> result = new HashMap<>();
        result.put("docId", docId);
        result.put("deleted", deleted);
        if (libraryId != null) {
            result.put("libraryId", libraryId);
            result.put("libraryUnmarked", true);
        }
        return result;
    }

    /** 读取依尼人设 prompt（对话主链路见 {@link AgentRagChatService}）。 */
    public String personaPrompt() {
        return promptProperties.getPersona();
    }

    private void maybeSyncMedicineLibrary(KnowledgeIngestRequest request) {
        if (!Boolean.TRUE.equals(request.getSyncToLibrary())) {
            return;
        }
        if (request.getLibraryId() != null) {
            return;
        }
        if (!StringUtils.hasText(request.getTradeName()) && !StringUtils.hasText(request.getGenericName())) {
            throw new BizException(LIBRARY_WRITE_NAME_REQUIRED);
        }
        MedicineLibrary lib = new MedicineLibrary();
        lib.setTradeName(StringUtils.hasText(request.getTradeName())
                ? request.getTradeName().trim()
                : request.getGenericName().trim());
        lib.setGenericName(request.getGenericName());
        lib.setApprovalNumber(request.getApprovalNumber());
        lib.setManufacturer(request.getManufacturer());
        lib.setIndication(request.getIndication());
        lib.setDosageSummary(request.getDosageSummary());
        lib.setDailyFrequency(request.getDailyFrequency());
        lib.setDoseText(request.getDoseText());
        lib.setTotalAmountText(request.getTotalAmountText());
        lib.setUsageMethod(request.getUsageMethod());
        lib.setIsQuantifiable(request.getIsQuantifiable());
        lib.setMealTiming(request.getMealTiming());
        lib.setSuggestedSlots(request.getSuggestedSlots());
        lib.setWarnings(request.getWarnings());
        lib.setContraindications(request.getContraindications());
        lib.setCategory(request.getCategory());
        lib.setIsNationalDrug(request.getIsNationalDrug());
        medicineLibraryService.save(lib);
        if (lib.getId() == null) {
            throw new BizException(LIBRARY_WRITE_NO_ID);
        }
        request.setLibraryId(lib.getId());
    }

    private JSONObject scrollPoints(String collection, Object offset, int limit) {
        return scrollPoints(collection, offset, limit, null);
    }

    private JSONObject scrollPoints(String collection, Object offset, int limit, JSONObject filter) {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        String base = String.format("%s://%s:%d",
                q.isUseTls() ? "https" : "http", q.getHost(), q.getHttpPort());
        JSONObject body = new JSONObject();
        body.set("limit", limit);
        body.set("with_payload", true);
        body.set("with_vector", false);
        if (filter != null) {
            body.set("filter", filter);
        }
        if (offset != null && !JSONUtil.isNull(offset)) {
            body.set("offset", offset);
        }
        HttpRequest req = HttpRequest.post(base + "/collections/" + collection + "/points/scroll")
                .timeout(30_000)
                .body(body.toString());
        if (StringUtils.hasText(q.getApiKey())) {
            req.header("api-key", q.getApiKey());
        }
        HttpResponse resp = req.execute();
        if (!resp.isOk()) {
            log.error("列出知识库失败 HTTP {}: {}", resp.getStatus(), resp.body());
            throw new BizException(KNOWLEDGE_LIST_FAILED);
        }
        JSONObject root = JSONUtil.parseObj(resp.body());
        JSONObject result = root.getJSONObject("result");
        if (result == null) {
            log.error("列出知识库返回无 result: {}", resp.body());
            throw new BizException(KNOWLEDGE_LIST_FAILED);
        }
        return result;
    }

    private static JSONObject matchKeywordFilter(String key, String value) {
        JSONObject match = new JSONObject();
        match.set("value", value);
        JSONObject cond = new JSONObject();
        cond.set("key", key);
        cond.set("match", match);
        JSONArray must = new JSONArray();
        must.add(cond);
        JSONObject filter = new JSONObject();
        filter.set("must", must);
        return filter;
    }

    private Long findLibraryIdByDocId(String collection, String docId) {
        JSONObject page = scrollPoints(collection, null, 1, matchKeywordFilter("doc_id", docId));
        JSONArray points = page.getJSONArray("points");
        if (points == null || points.isEmpty()) {
            return null;
        }
        return extractLibraryId(points.getJSONObject(0));
    }

    private Long findLibraryIdByPointId(String collection, String pointId) {
        // 无按 id 精确 scroll 的简便 filter：扫一页兜底（legacy 极少）
        Object offset = null;
        for (int guard = 0; guard < 50; guard++) {
            JSONObject page = scrollPoints(collection, offset, 100);
            JSONArray points = page.getJSONArray("points");
            if (points == null || points.isEmpty()) {
                break;
            }
            for (int i = 0; i < points.size(); i++) {
                JSONObject point = points.getJSONObject(i);
                if (point != null && pointId.equals(String.valueOf(point.get("id")))) {
                    return extractLibraryId(point);
                }
            }
            offset = page.get("next_page_offset");
            if (offset == null || JSONUtil.isNull(offset)) {
                break;
            }
        }
        return null;
    }

    private static Long extractLibraryId(JSONObject point) {
        if (point == null) {
            return null;
        }
        JSONObject payload = point.getJSONObject("payload");
        if (payload == null || payload.get("library_id") == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(payload.get("library_id")));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** @return 删除点数估计（Qdrant 异步删除时用过滤命中数） */
    private int deletePointsByDocId(String collection, String docId) {
        // 先统计命中数，便于前端提示
        int hit = 0;
        Object offset = null;
        JSONObject filter = matchKeywordFilter("doc_id", docId);
        for (int guard = 0; guard < 50; guard++) {
            JSONObject page = scrollPoints(collection, offset, 100, filter);
            JSONArray points = page.getJSONArray("points");
            if (points == null || points.isEmpty()) {
                break;
            }
            hit += points.size();
            offset = page.get("next_page_offset");
            if (offset == null || JSONUtil.isNull(offset)) {
                break;
            }
        }
        if (hit == 0) {
            return 0;
        }
        JSONObject body = new JSONObject();
        body.set("filter", filter);
        qdrantDelete(collection, body);
        return hit;
    }

    private int deletePointsByIds(String collection, List<Object> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        JSONObject body = new JSONObject();
        body.set("points", ids);
        qdrantDelete(collection, body);
        return ids.size();
    }

    private void qdrantDelete(String collection, JSONObject body) {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        String base = String.format("%s://%s:%d",
                q.isUseTls() ? "https" : "http", q.getHost(), q.getHttpPort());
        // wait=true：管理端删除后立刻刷新列表可见
        HttpRequest req = HttpRequest.post(base + "/collections/" + collection + "/points/delete?wait=true")
                .timeout(60_000)
                .body(body.toString());
        if (StringUtils.hasText(q.getApiKey())) {
            req.header("api-key", q.getApiKey());
        }
        HttpResponse resp = req.execute();
        if (!resp.isOk()) {
            log.error("删除知识库失败 HTTP {}: {}", resp.getStatus(), resp.body());
            throw new BizException(KNOWLEDGE_DELETE_FAILED);
        }
    }

    /** Qdrant point id 可能是整数或 UUID 字符串。 */
    private static Object parsePointId(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ignored) {
            return s;
        }
    }

    private void ensureAgentEnabled() {
        if (!agentProperties.isEnabled()) {
            log.error("依尼 Agent 未启用（mediwise.agent.enabled=false）");
            throw new BizException(AGENT_NOT_ENABLED);
        }
    }

    private VectorStore requireVectorStore() {
        if (!agentProperties.getRag().isEnabled()) {
            log.error("RAG 未启用：请在 mediwise-agent.yaml 配置 embedding 后将 mediwise.agent.rag.enabled 设为 true");
            throw new BizException(RAG_CONFIG_INCOMPLETE);
        }
        VectorStore store = vectorStoreProvider.getIfAvailable();
        if (store == null) {
            log.error("向量库未装配，请检查 RAG / Qdrant / Embedding 配置后重启");
            throw new BizException(VECTOR_STORE_UNAVAILABLE);
        }
        return store;
    }

    /** 分类 / 是否国药一律由批准文号推断。 */
    private static void normalizeRequest(KnowledgeIngestRequest request) {
        request.setIsNationalDrug(ApprovalNumberUtil.isNationalDrug(request.getApprovalNumber()));
        String category = ApprovalNumberUtil.inferCategory(request.getApprovalNumber());
        request.setCategory(StringUtils.hasText(category) ? category : "其他");
        if (!StringUtils.hasText(request.getSource())) {
            request.setSource("manual");
        }
    }

    private static KnowledgeIngestRequest fromLibrary(MedicineLibrary lib) {
        KnowledgeIngestRequest r = new KnowledgeIngestRequest();
        r.setLibraryId(lib.getId());
        r.setTradeName(lib.getTradeName());
        r.setGenericName(lib.getGenericName());
        r.setApprovalNumber(lib.getApprovalNumber());
        r.setManufacturer(lib.getManufacturer());
        r.setIndication(lib.getIndication());
        r.setDosageSummary(lib.getDosageSummary());
        r.setDailyFrequency(lib.getDailyFrequency());
        r.setDoseText(lib.getDoseText());
        r.setTotalAmountText(lib.getTotalAmountText());
        r.setUsageMethod(lib.getUsageMethod());
        r.setIsQuantifiable(lib.getIsQuantifiable());
        r.setMealTiming(lib.getMealTiming());
        r.setSuggestedSlots(lib.getSuggestedSlots());
        r.setWarnings(lib.getWarnings());
        r.setContraindications(lib.getContraindications());
        r.setCategory(lib.getCategory());
        r.setIsNationalDrug(lib.getIsNationalDrug());
        return r;
    }

    private static String buildIngestBody(KnowledgeIngestRequest r) {
        StringBuilder sb = new StringBuilder();
        appendLine(sb, "商品名称", r.getTradeName());
        appendLine(sb, "通用名称", r.getGenericName());
        appendLine(sb, "批准文号", r.getApprovalNumber());
        appendLine(sb, "生产单位", r.getManufacturer());
        appendLine(sb, "分类", r.getCategory());
        if (r.getIsNationalDrug() != null) {
            appendLine(sb, "是否国药", Boolean.TRUE.equals(r.getIsNationalDrug()) ? "是" : "否");
        }
        appendLine(sb, "适应症", r.getIndication());
        appendLine(sb, "用法用量摘要", r.getDosageSummary());
        if (r.getDailyFrequency() != null) {
            appendLine(sb, "每日次数", r.getDailyFrequency() + " 次");
        }
        appendLine(sb, "单次用量", r.getDoseText());
        appendLine(sb, "药品总量", r.getTotalAmountText());
        appendLine(sb, "用药方式", r.getUsageMethod());
        if (r.getIsQuantifiable() != null) {
            appendLine(sb, "能否量化", Boolean.TRUE.equals(r.getIsQuantifiable()) ? "能" : "不能");
        }
        appendLine(sb, "餐时", r.getMealTiming());
        appendLine(sb, "建议使用时段", r.getSuggestedSlots());
        appendLine(sb, "注意事项", r.getWarnings());
        appendLine(sb, "禁忌", r.getContraindications());
        if (StringUtils.hasText(r.getExtraContent())) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(r.getExtraContent().trim());
        }
        return sb.toString().trim();
    }

    private static void appendLine(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append('\n');
        }
        sb.append("【").append(label).append("】").append(value.trim());
    }

    private static Map<String, Object> buildMetadata(KnowledgeIngestRequest r, String docId) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("doc_id", docId);
        meta.put("source", StringUtils.hasText(r.getSource()) ? r.getSource() : "manual");
        putMeta(meta, "trade_name", r.getTradeName());
        putMeta(meta, "generic_name", r.getGenericName());
        putMeta(meta, "drug_name", displayName(r));
        putMeta(meta, "approval_number", r.getApprovalNumber());
        putMeta(meta, "manufacturer", r.getManufacturer());
        putMeta(meta, "category", r.getCategory());
        putMeta(meta, "indication", r.getIndication());
        putMeta(meta, "dosage_summary", r.getDosageSummary());
        putMeta(meta, "dose_text", r.getDoseText());
        putMeta(meta, "total_amount_text", r.getTotalAmountText());
        putMeta(meta, "usage_method", r.getUsageMethod());
        putMeta(meta, "meal_timing", r.getMealTiming());
        putMeta(meta, "suggested_slots", r.getSuggestedSlots());
        putMeta(meta, "warnings", r.getWarnings());
        putMeta(meta, "contraindications", r.getContraindications());
        if (r.getDailyFrequency() != null) {
            meta.put("daily_frequency", r.getDailyFrequency());
        }
        if (r.getIsQuantifiable() != null) {
            meta.put("is_quantifiable", r.getIsQuantifiable());
        }
        if (r.getIsNationalDrug() != null) {
            meta.put("is_national_drug", r.getIsNationalDrug());
        }
        if (r.getLibraryId() != null) {
            // Spring AI Qdrant 不支持 Long payload，写成字符串
            meta.put("library_id", String.valueOf(r.getLibraryId()));
        }
        return meta;
    }

    private static void putMeta(Map<String, Object> meta, String key, String value) {
        if (StringUtils.hasText(value)) {
            meta.put(key, value.trim());
        }
    }

    private static String displayName(KnowledgeIngestRequest r) {
        if (StringUtils.hasText(r.getTradeName())) {
            return r.getTradeName().trim();
        }
        if (StringUtils.hasText(r.getGenericName())) {
            return r.getGenericName().trim();
        }
        return "";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static final class Agg {
        int chunkCount;
        String tradeName;
        String genericName;
        String drugName;
        String approvalNumber;
        String source;
        Long libraryId;
    }
}
