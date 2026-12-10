package com.mediwise.agent.service;

import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeSearchRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.common.exception.BizException;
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
 * 依尼药品知识库：状态探测 + 文本入库 + 管理端相似度试检索。
 * <p>用户对话检索拼 Prompt 见 {@link AgentRagChatService}；本类侧重运维入库与探测。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private final AgentProperties agentProperties;
    private final AgentPromptProperties promptProperties;
    private final QdrantProbeService qdrantProbeService;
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
        VectorStore vectorStore = requireVectorStore();
        TokenTextSplitter splitter = textSplitterProvider.getIfAvailable();
        if (splitter == null) {
            throw new BizException("文本切分器未装配，请检查 RAG 配置");
        }

        String docId = StringUtils.hasText(request.getDocId())
                ? request.getDocId()
                : UUID.randomUUID().toString().replace("-", "");
        String prefix = buildChunkPrefix(request);
        Document seed = new Document(prefix + request.getContent().trim(), buildMetadata(request, docId));
        List<Document> chunks = splitter.apply(List.of(seed));
        // 切分后补齐 metadata（部分 splitter 会丢字段）
        chunks = chunks.stream()
                .map(d -> new Document(d.getText(), mergeMeta(d.getMetadata(), buildMetadata(request, docId))))
                .collect(Collectors.toList());
        vectorStore.add(chunks);
        log.info("依尼知识库入库：docId={}, chunks={}, drug={}", docId, chunks.size(), request.getDrugName());
        return Map.of(
                "docId", docId,
                "chunkCount", chunks.size(),
                "collection", agentProperties.getRag().getCollectionName());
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
            // Spring AI filter 表达式：metadata 字段名与入库时一致
            builder.filterExpression("drug_name == '" + escapeFilter(request.getDrugName()) + "'");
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

    private static String buildChunkPrefix(KnowledgeIngestRequest request) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(request.getDrugName())) {
            sb.append("【药名】").append(request.getDrugName().trim());
        }
        if (StringUtils.hasText(request.getSection())) {
            if (!sb.isEmpty()) {
                sb.append("｜");
            }
            sb.append("【章节】").append(request.getSection().trim());
        }
        if (!sb.isEmpty()) {
            sb.append('\n');
        }
        return sb.toString();
    }

    private static Map<String, Object> buildMetadata(KnowledgeIngestRequest request, String docId) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("doc_id", docId);
        if (StringUtils.hasText(request.getDrugName())) {
            meta.put("drug_name", request.getDrugName().trim());
        }
        if (StringUtils.hasText(request.getSection())) {
            meta.put("section", request.getSection().trim());
        }
        meta.put("source", StringUtils.hasText(request.getSource()) ? request.getSource() : "manual");
        return meta;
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
