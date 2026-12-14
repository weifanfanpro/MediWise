package com.mediwise.agent.service;

import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeSearchRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 依尼药品知识库：状态探测 + 结构化入库 + 管理端相似度试检索。
 * <p>入库字段与药品库对齐；若带 {@code libraryId}，成功后标记药品库 status=in_kb。</p>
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
    /** RAG 关闭时这些 Bean 不存在，用 ObjectProvider 避免强依赖。 */
    private final ObjectProvider<VectorStore> vectorStoreProvider;
    private final ObjectProvider<TokenTextSplitter> textSplitterProvider;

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
        normalizeRequest(request);
        String body = buildIngestBody(request);
        if (!StringUtils.hasText(body)) {
            throw new BizException("请至少填写商品名/通用名及一项药品资料或补充正文");
        }

        VectorStore vectorStore = requireVectorStore();
        TokenTextSplitter splitter = textSplitterProvider.getIfAvailable();
        if (splitter == null) {
            throw new BizException("文本切分器未装配，请检查 RAG 配置");
        }

        String docId = StringUtils.hasText(request.getDocId())
                ? request.getDocId()
                : UUID.randomUUID().toString().replace("-", "");
        Document seed = new Document(body, buildMetadata(request, docId));
        List<Document> chunks = splitter.apply(List.of(seed));
        chunks = chunks.stream()
                .map(d -> new Document(d.getText(), mergeMeta(d.getMetadata(), buildMetadata(request, docId))))
                .collect(Collectors.toList());
        vectorStore.add(chunks);

        // 关联药品库：标记已进知识库，便于后续双向联动
        if (request.getLibraryId() != null) {
            medicineLibraryService.markKnowledgeBase(request.getLibraryId(), true);
        }

        String display = displayName(request);
        log.info("依尼知识库入库：docId={}, chunks={}, drug={}, libraryId={}",
                docId, chunks.size(), display, request.getLibraryId());
        Map<String, Object> result = new HashMap<>();
        result.put("docId", docId);
        result.put("chunkCount", chunks.size());
        result.put("collection", agentProperties.getRag().getCollectionName());
        result.put("displayName", display);
        if (request.getLibraryId() != null) {
            result.put("libraryId", request.getLibraryId());
            result.put("libraryMarkedInKb", true);
        }
        return result;
    }

    public List<Map<String, Object>> search(KnowledgeSearchRequest request) {
        ensureAgentEnabled();
        VectorStore vectorStore = requireVectorStore();
        int topK = request.getTopK() != null && request.getTopK() > 0
                ? request.getTopK()
                : agentProperties.getRag().getTopK();

        SearchRequest.Builder builder = SearchRequest.builder()
                .query(request.getQuery())
                .topK(topK)
                .similarityThreshold(agentProperties.getRag().getSimilarityThreshold());
        if (StringUtils.hasText(request.getDrugName())) {
            String name = escapeFilter(request.getDrugName().trim());
            // 兼容旧 metadata.drug_name 与新 trade_name / generic_name
            builder.filterExpression(
                    "drug_name == '" + name + "' || trade_name == '" + name + "' || generic_name == '" + name + "'");
        }
        List<Document> docs = vectorStore.similaritySearch(builder.build());
        return docs.stream().map(d -> {
            Map<String, Object> row = new HashMap<>();
            row.put("content", d.getText());
            row.put("metadata", d.getMetadata());
            row.put("score", d.getScore());
            return row;
        }).collect(Collectors.toList());
    }

    /** 读取依尼人设 prompt（对话主链路见 {@link AgentRagChatService}）。 */
    public String personaPrompt() {
        return promptProperties.getPersona();
    }

    private void ensureAgentEnabled() {
        if (!agentProperties.isEnabled()) {
            throw new BizException("依尼 Agent 未启用（mediwise.agent.enabled=false）");
        }
    }

    private VectorStore requireVectorStore() {
        if (!agentProperties.getRag().isEnabled()) {
            throw new BizException("RAG 未启用：请在 mediwise-agent.yaml 配置 embedding 后将 mediwise.agent.rag.enabled 设为 true");
        }
        VectorStore store = vectorStoreProvider.getIfAvailable();
        if (store == null) {
            throw new BizException("向量库未装配，请检查 RAG / Qdrant / Embedding 配置后重启");
        }
        return store;
    }

    private static void normalizeRequest(KnowledgeIngestRequest request) {
        if (request.getIsNationalDrug() == null) {
            request.setIsNationalDrug(ApprovalNumberUtil.isNationalDrug(request.getApprovalNumber()));
        }
        if (!StringUtils.hasText(request.getCategory())) {
            request.setCategory(ApprovalNumberUtil.inferCategory(request.getApprovalNumber()));
        }
        if (!StringUtils.hasText(request.getSource())) {
            request.setSource("manual");
        }
    }

    /**
     * 将结构化字段拼成可切分正文，供 Embedding；extraContent 追加在末尾。
     */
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
        // 兼容旧检索 / RAG 药名过滤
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
            meta.put("library_id", r.getLibraryId());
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

    private static Map<String, Object> mergeMeta(Map<String, Object> left, Map<String, Object> right) {
        Map<String, Object> merged = new HashMap<>();
        if (left != null) {
            merged.putAll(left);
        }
        if (right != null) {
            merged.putAll(right);
        }
        return merged;
    }

    private static String escapeFilter(String raw) {
        return raw.replace("\\", "\\\\").replace("'", "\\'");
    }
}
