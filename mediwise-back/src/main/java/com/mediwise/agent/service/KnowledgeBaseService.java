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
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 非结构化健康知识库：面向健康科普、症状问答、用药指南、PDF/文本说明书的分块入库、列表与删除。
 * <p>只操作 Qdrant 向量库，不读写也不修改 {@code medicine_library.status} 等药品库状态；
 * 药品说明结构化咨询由 MySQL 轨道独立完成。</p>
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    /** 默认知识分类：健康科普。 */
    private static final String DEFAULT_KB_TYPE = "health_guide";

    /** 单次 Embedding API 批量上限：硅基流动对单批 input 条数有限制，分批请求更稳妥。 */
    private static final int EMBED_BATCH_SIZE = 16;

    /** Agent 总开关、RAG 分块参数及 Qdrant 连接配置。 */
    private final AgentProperties agentProperties;

    /** 依尼人设等提示词配置。 */
    private final AgentPromptProperties promptProperties;

    /** Qdrant HTTP 连通性探测服务。 */
    private final QdrantProbeService qdrantProbeService;

    /** RAG 关闭时 EmbeddingStore / EmbeddingModel 不存在，用 ObjectProvider 避免强依赖。 */
    private final ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider;

    /** 向量模型提供者；RAG 未启用或未装配时可能无实例。 */
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    /**
     * 汇总 Agent、RAG、Embedding 配置状态及 Qdrant 实时探测结果（管理端状态卡片用）。
     * 不要求 Agent 或 RAG 开启，Qdrant 不可达时也可正常返回配置态。
     *
     * @return 运行状态视图对象
     */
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

    /**
     * 非结构化长文本分块入库：按段落 → 行 → 句子递归切分并保留重叠，写入标题/类型/来源/块序号 metadata。
     * 若传入已有 {@code docId}，先清理同 doc_id 旧分块实现覆盖更新。
     *
     * @param request 非结构化文档入库请求
     * @return docId、chunkCount、title、kbType、source、collection 等入库摘要
     * @throws BizException 以下场景抛出：Agent 未启用（AGENT_NOT_ENABLED）；标题为空（TITLE_REQUIRED）；
     *                      正文为空或分块后无有效非空块（KB_DOC_CONTENT_REQUIRED）；RAG 未启用（RAG_CONFIG_INCOMPLETE）；
     *                      向量存储或 EmbeddingModel 未装配（VECTOR_STORE_UNAVAILABLE）；
     *                      覆盖前删除旧点、Embedding 向量化或向量写入失败（KNOWLEDGE_INGEST_FAILED）
     */
    public Map<String, Object> ingestText(KnowledgeIngestRequest request) {
        ensureAgentEnabled();
        if (request == null || !StringUtils.hasText(request.getTitle())) {
            throw new BizException(TITLE_REQUIRED);
        }
        if (!StringUtils.hasText(request.getContent())) {
            throw new BizException(KB_DOC_CONTENT_REQUIRED);
        }

        EmbeddingStore<TextSegment> embeddingStore = requireEmbeddingStore();
        EmbeddingModel embeddingModel = requireEmbeddingModel();

        String title = request.getTitle().trim();
        String kbType = StringUtils.hasText(request.getKbType()) ? request.getKbType().trim() : DEFAULT_KB_TYPE;
        String source = StringUtils.hasText(request.getSource()) ? request.getSource().trim() : "manual";
        // 传入 docId 视为覆盖更新；否则生成 32 位无连字符 UUID 作为新文档 ID
        boolean overwrite = StringUtils.hasText(request.getDocId());
        String docId = overwrite ? request.getDocId().trim() : UUID.randomUUID().toString().replace("-", "");
        String collection = agentProperties.getRag().getCollectionName();

        Map<String, Object> baseMeta = new LinkedHashMap<>();
        baseMeta.put("doc_id", docId);
        baseMeta.put("title", title);
        baseMeta.put("kb_type", kbType);
        baseMeta.put("source", source);

        // 单块下限 100 字符，重叠长度限制在 [0, 块长/2] 区间，防止死循环或过度重复
        int maxSegmentSize = Math.max(100, agentProperties.getRag().getChunkTokenSize());
        int overlapSize = Math.max(0, Math.min(agentProperties.getRag().getChunkOverlapTokens(), maxSegmentSize / 2));
        DocumentSplitter splitter = DocumentSplitters.recursive(maxSegmentSize, overlapSize);
        Document document = Document.from(request.getContent().trim(), Metadata.from(baseMeta));
        List<TextSegment> rawSegments = splitter.split(document);

        // 剔除空白分块并按实际有效块顺序重排 chunk_index
        List<TextSegment> segments = new ArrayList<>(rawSegments.size());
        for (int i = 0; i < rawSegments.size(); i++) {
            String text = rawSegments.get(i).text() == null ? "" : rawSegments.get(i).text().trim();
            if (!text.isEmpty()) {
                Map<String, Object> meta = new LinkedHashMap<>(baseMeta);
                meta.put("chunk_index", segments.size());
                segments.add(TextSegment.from(text, Metadata.from(meta)));
            }
        }
        if (segments.isEmpty()) {
            throw new BizException(KB_DOC_CONTENT_REQUIRED);
        }

        try {
            // 覆盖更新先按 doc_id 清理旧向量点，再按批次生成向量并写入 Qdrant
            if (overwrite) {
                deletePointsByDocId(collection, docId);
            }
            for (int from = 0; from < segments.size(); from += EMBED_BATCH_SIZE) {
                List<TextSegment> batch = segments.subList(from, Math.min(from + EMBED_BATCH_SIZE, segments.size()));
                List<Embedding> embeddings = embeddingModel.embedAll(batch).content();
                if (embeddings == null || embeddings.size() != batch.size()) {
                    throw new IllegalStateException("Embedding 返回数量与分块数量不一致");
                }
                embeddingStore.addAll(embeddings, batch);
            }
        } catch (Exception e) {
            log.error("非结构化知识入库失败 docId={}, title={}: {}", docId, title, e.getMessage(), e);
            throw new BizException(KNOWLEDGE_INGEST_FAILED);
        }

        log.info("非结构化知识入库完成：docId={}, title={}, kbType={}, chunks={}", docId, title, kbType, segments.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("docId", docId);
        result.put("chunkCount", segments.size());
        result.put("collection", collection);
        result.put("title", title);
        result.put("kbType", kbType);
        result.put("source", source);
        return result;
    }

    /**
     * 从 Qdrant 拉取全部点并按 doc_id 聚合为文档列表（管理端展示用）。
     * 兼容读取历史无 title/kb_type 字段的向量点（标题回退 drug_name / trade_name，无 doc_id 时按药名/文号/点 ID 合成 legacy ID）。
     *
     * @return 按 doc_id 聚合后的文档列表（可能为空列表）
     * @throws BizException Agent 未启用（AGENT_NOT_ENABLED）、RAG 未开启（RAG_LIST_DISABLED）或 Qdrant 分页查询失败（KNOWLEDGE_LIST_FAILED）时抛出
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
        // 最多翻 200 页（约 2 万个点）防止异常游标导致死循环
        while (guard++ < 200) {
            JSONObject page = scrollPoints(collection, offset, 100, null);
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
                    // 历史无 doc_id 的向量点按 legacy:药名|文号|pointId 归组，删除时按末尾 pointId 定位
                    docId = "legacy:" + nullToEmpty(payload.getStr("drug_name"))
                            + "|" + nullToEmpty(payload.getStr("approval_number"))
                            + "|" + point.get("id");
                }
                Agg agg = byDoc.computeIfAbsent(docId, k -> new Agg());
                agg.chunkCount++;
                if (!StringUtils.hasText(agg.title)) {
                    agg.title = firstNonBlank(payload.getStr("title"), payload.getStr("drug_name"),
                            payload.getStr("trade_name"));
                }
                if (!StringUtils.hasText(agg.kbType)) {
                    agg.kbType = payload.getStr("kb_type");
                }
                if (!StringUtils.hasText(agg.source)) {
                    agg.source = payload.getStr("source");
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
            list.add(KnowledgeDocVO.builder()
                    .docId(e.getKey())
                    .title(StringUtils.hasText(a.title) ? a.title : e.getKey())
                    .kbType(a.kbType)
                    .source(a.source)
                    .chunkCount(a.chunkCount)
                    .build());
        }
        return list;
    }

    /**
     * 按 doc_id 删除知识文档全部分块（仅删除 Qdrant 向量点，不回退任何药品库标记）。
     * <p>legacy 文档 ID 形如 {@code legacy:药名|文号|pointId}，按点 ID 删除。</p>
     *
     * @param docId 业务文档 ID 或 legacy 前缀的兼容 ID
     * @return 包含 docId 与实际/预估删除点数量 deleted 的结果 Map
     * @throws BizException Agent 未启用（AGENT_NOT_ENABLED）、RAG 未开启（RAG_DELETE_DISABLED）、
     *                      docId 为空（DOC_ID_REQUIRED）、legacy ID 格式非法（OLD_DOC_ID_INVALID）、
     *                      未找到匹配向量点（DOC_NOT_FOUND）或 Qdrant 删除请求失败（KNOWLEDGE_DELETE_FAILED）时抛出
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
        int deleted;

        if (docId.startsWith("legacy:")) {
            // legacy ID 取最后一个 '|' 之后的部分作为 Qdrant point ID（兼容药名中含 '|' 的情况）
            int sep = docId.lastIndexOf('|');
            if (sep < 0 || sep >= docId.length() - 1) {
                throw new BizException(OLD_DOC_ID_INVALID);
            }
            String pointId = docId.substring(sep + 1);
            deleted = deletePointsByIds(collection, List.of(parsePointId(pointId)));
        } else {
            deleted = deletePointsByDocId(collection, docId);
        }

        if (deleted <= 0) {
            throw new BizException(DOC_NOT_FOUND);
        }
        log.info("非结构化知识删除：docId={}, points≈{}", docId, deleted);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("docId", docId);
        result.put("deleted", deleted);
        return result;
    }

    /**
     * 读取依尼人设 prompt（对话主链路见 {@link AgentRagChatService}）。
     *
     * @return 配置的人设 system prompt 文本（未配置时可能为空字符串）
     */
    public String personaPrompt() {
        return promptProperties.getPersona();
    }

    /**
     * 调用 Qdrant REST scroll 接口分页读取点（只取 payload、不取向量，单次超时 30 秒）。
     *
     * @param collection collection 名称
     * @param offset     上一页返回的 next_page_offset；首页传 null
     * @param limit      单页最大点数
     * @param filter     Qdrant 过滤条件 JSON，不需要过滤时传 null
     * @return 响应中的 result 对象（含 points 与 next_page_offset）
     * @throws BizException HTTP 非 200 或响应缺少 result 字段时抛出（KNOWLEDGE_LIST_FAILED）
     */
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

    /**
     * 构造 Qdrant payload 关键词等值过滤条件（must match）。
     *
     * @param key   payload 字段名
     * @param value 匹配的字符串值
     * @return Qdrant filter JSON 对象
     */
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

    /**
     * 先按 doc_id 分页统计命中的向量点数，再按同一过滤条件同步删除全部命中点。
     *
     * @param collection collection 名称
     * @param docId      业务文档 ID
     * @return 删除点数估计（分页统计的命中点数）；无命中返回 0 且不发起删除请求
     * @throws BizException 分页查询失败（KNOWLEDGE_LIST_FAILED）或删除请求失败（KNOWLEDGE_DELETE_FAILED）时抛出
     */
    private int deletePointsByDocId(String collection, String docId) {
        int hit = 0;
        Object offset = null;
        JSONObject filter = matchKeywordFilter("doc_id", docId);
        // 最多统计 50 页（5000 点），超出部分不影响后续按 filter 整体删除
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

    /**
     * 按 Qdrant 点 ID 列表同步删除向量点。
     *
     * @param collection collection 名称
     * @param ids        点 ID 列表（Long 或 UUID 字符串）
     * @return 请求删除的 ID 数量；ids 为空时返回 0
     * @throws BizException Qdrant 删除请求失败时抛出（KNOWLEDGE_DELETE_FAILED）
     */
    private int deletePointsByIds(String collection, List<Object> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        JSONObject body = new JSONObject();
        body.set("points", ids);
        qdrantDelete(collection, body);
        return ids.size();
    }

    /**
     * 调用 Qdrant REST delete 接口执行删除（带 wait=true 同步等待落盘结果，超时 60 秒）。
     *
     * @param collection collection 名称
     * @param body       删除请求体 JSON（含 filter 或 points 字段）
     * @throws BizException HTTP 非 200 时抛出（KNOWLEDGE_DELETE_FAILED）
     */
    private void qdrantDelete(String collection, JSONObject body) {
        AgentProperties.Qdrant q = agentProperties.getQdrant();
        String base = String.format("%s://%s:%d",
                q.isUseTls() ? "https" : "http", q.getHost(), q.getHttpPort());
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

    /**
     * 将字符串形式的点 ID 解析为 Qdrant 接受的类型（整数或 UUID 字符串）。
     *
     * @param raw 原始点 ID 字符串
     * @return 可解析为整数时返回 Long，否则返回去首尾空白后的原字符串；raw 为 null 时返回 null
     */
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

    /**
     * 校验 Agent 总开关是否开启。
     *
     * @throws BizException Agent 未启用时抛出（AGENT_NOT_ENABLED）
     */
    private void ensureAgentEnabled() {
        if (!agentProperties.isEnabled()) {
            log.error("依尼 Agent 未启用（mediwise.agent.enabled=false）");
            throw new BizException(AGENT_NOT_ENABLED);
        }
    }

    /**
     * 获取已装配的向量存储实例，同时校验 RAG 开关已开启。
     *
     * @return 可用的 EmbeddingStore 实例
     * @throws BizException RAG 未开启（RAG_CONFIG_INCOMPLETE）或向量存储 Bean 未装配（VECTOR_STORE_UNAVAILABLE）时抛出
     */
    private EmbeddingStore<TextSegment> requireEmbeddingStore() {
        if (!agentProperties.getRag().isEnabled()) {
            log.error("RAG 未启用：请配置 embedding 后将 mediwise.agent.rag.enabled 设为 true");
            throw new BizException(RAG_CONFIG_INCOMPLETE);
        }
        EmbeddingStore<TextSegment> store = embeddingStoreProvider.getIfAvailable();
        if (store == null) {
            log.error("向量库未装配，请检查 RAG / Qdrant / Embedding 配置后重启");
            throw new BizException(VECTOR_STORE_UNAVAILABLE);
        }
        return store;
    }

    /**
     * 获取已装配的 EmbeddingModel 实例。
     *
     * @return 可用的 EmbeddingModel 实例
     * @throws BizException EmbeddingModel Bean 未装配时抛出（VECTOR_STORE_UNAVAILABLE）
     */
    private EmbeddingModel requireEmbeddingModel() {
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        if (model == null) {
            log.error("EmbeddingModel 未装配，请检查 RAG / Embedding 配置后重启");
            throw new BizException(VECTOR_STORE_UNAVAILABLE);
        }
        return model;
    }

    /**
     * 返回参数列表中首个非空白字符串。
     *
     * @param values 候选字符串（可变参数）
     * @return 首个非空白字符串；均不符合时返回 null
     */
    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v;
            }
        }
        return null;
    }

    /**
     * 将 null 转为空字符串，非 null 原样返回。
     *
     * @param s 原始字符串
     * @return 非 null 字符串
     */
    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * 按 doc_id 聚合文档列表时的内存累加器（仅服务于单次 listDocuments 调用）。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    private static final class Agg {
        /** 累计命中的分块（向量点）数量。 */
        int chunkCount;

        /** 文档标题（首个非空值）。 */
        String title;

        /** 知识分类（首个非空值）。 */
        String kbType;

        /** 来源标识（首个非空值）。 */
        String source;
    }
}
