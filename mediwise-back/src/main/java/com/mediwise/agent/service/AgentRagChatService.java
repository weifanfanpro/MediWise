package com.mediwise.agent.service;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * 非结构化健康知识检索（可选 RAG）：基于 LangChain4j + Qdrant 面向健康科普、症状咨询、
 * 用药指南、PDF/文本说明书等向量分块做语义检索与 prompt 拼装。
 * <p>边界：结构化药品说明咨询只走 MySQL（{@code DrugKnowledgeQueryService}），不经过本服务；
 * 本服务仅服务于健康问答与通用非结构化知识问答。</p>
 * <p>{@code mediwise.agent.rag.enabled=false} 或检索异常时返回空列表 / skipped 结果，不阻断主对话。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentRagChatService {

    /** 只检索非结构化知识文档分块（kb_type 白名单），避免向量库中混入的旧药品整药数据进入健康问答。 */
    private static final Filter NON_STRUCTURED_KB_FILTER =
            metadataKey("kb_type").isEqualTo("health_guide")
                    .or(metadataKey("kb_type").isEqualTo("symptom_qa"))
                    .or(metadataKey("kb_type").isEqualTo("drug_label_pdf"));

    private final AgentProperties agentProperties;
    private final AgentPromptProperties promptProperties;
    private final ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider;
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    /**
     * 尝试为非结构化问答做知识库语义增强（含人设与兜底说明的完整 system prompt）。
     *
     * @param userQuery 用户原话
     * @param contextHint 可选上下文提示词（拼入检索 query，不做 metadata 过滤）
     * @return 增强结果；未启用 / 不可用 / 异常时 skipped=true
     */
    public AugmentResult tryAugment(String userQuery, String contextHint) {
        if (!isAvailable() || !StringUtils.hasText(userQuery)) {
            return AugmentResult.inactive();
        }
        try {
            List<EmbeddingMatch<TextSegment>> hits = similaritySearch(userQuery, contextHint);
            String systemPrompt = buildSystemPrompt(hits);
            return new AugmentResult(false, systemPrompt, hits.size());
        } catch (Exception e) {
            // 检索失败不阻断对话：回退默认 system prompt
            log.warn("非结构化知识库检索失败，回退默认提示词: {}", e.getMessage());
            return AugmentResult.inactive();
        }
    }

    /**
     * 检索非结构化知识片段（仅做语义检索，不拼 prompt）。
     * 供健康问答板块自行判断命中后拼装提示词：未命中返回空列表以便平滑回退。
     *
     * @param userQuery 检索问题
     * @return 命中的向量匹配项；RAG 未启用、无命中或异常时返回空列表
     */
    public List<EmbeddingMatch<TextSegment>> retrieve(String userQuery) {
        return retrieve(userQuery, null);
    }

    /**
     * 检索非结构化知识片段（仅做语义检索，不拼 prompt）。
     *
     * @param userQuery   检索问题
     * @param contextHint 可选上下文提示（拼入检索 query）
     * @return 命中的向量匹配项；RAG 未启用、无命中或异常时返回空列表
     */
    public List<EmbeddingMatch<TextSegment>> retrieve(String userQuery, String contextHint) {
        if (!isAvailable() || !StringUtils.hasText(userQuery)) {
            return List.of();
        }
        try {
            return similaritySearch(userQuery, contextHint);
        } catch (Exception e) {
            log.warn("非结构化知识库检索失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 将命中的向量片段格式化为提示词上下文块，展示文档标题、类型、来源、相似度与正文片段。
     *
     * @param hits 检索命中的向量匹配项
     * @return 【知识库检索结果】文本块；hits 为空时返回空字符串
     */
    public String formatHitsContext(List<EmbeddingMatch<TextSegment>> hits) {
        if (hits == null || hits.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("【知识库检索结果】\n");
        int i = 1;
        for (EmbeddingMatch<TextSegment> match : hits) {
            TextSegment segment = match.embedded();
            Map<String, Object> meta = metaMap(segment);
            String title = firstText(meta, "title", "drug_name", "trade_name");
            String kbType = firstText(meta, "kb_type");
            String source = firstText(meta, "source");
            sb.append('[').append(i++).append(']');
            if (StringUtils.hasText(title)) {
                sb.append(" 文档标题=").append(title);
            }
            if (StringUtils.hasText(kbType)) {
                sb.append(" 类型=").append(kbType);
            }
            if (StringUtils.hasText(source)) {
                sb.append(" 来源=").append(source);
            }
            if (match.score() != null) {
                sb.append(String.format(" 相似度=%.3f", match.score()));
            }
            sb.append('\n');
            sb.append(segment != null && segment.text() != null ? segment.text().trim() : "").append("\n\n");
        }
        return sb.toString().trim();
    }

    public boolean isRagEnabled() {
        return isAvailable();
    }

    private boolean isAvailable() {
        return agentProperties.isEnabled() && agentProperties.getRag().isEnabled();
    }

    private List<EmbeddingMatch<TextSegment>> similaritySearch(String userQuery, String contextHint) {
        AgentProperties.Rag rag = agentProperties.getRag();
        String query = StringUtils.hasText(contextHint)
                ? contextHint.trim() + " " + userQuery.trim()
                : userQuery.trim();

        EmbeddingStore<TextSegment> store = embeddingStoreProvider.getIfAvailable();
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        if (store == null || model == null) {
            return List.of();
        }
        Embedding queryEmbedding = model.embed(query).content();
        // minScore 为 Qdrant 原生 cosine 相似度阈值（与 MediWiseQdrantEmbeddingStore 约定一致）
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(Math.max(1, rag.getTopK()))
                .minScore(rag.getSimilarityThreshold())
                .filter(NON_STRUCTURED_KB_FILTER)
                .build();
        return store.search(request).matches();
    }

    private String buildSystemPrompt(List<EmbeddingMatch<TextSegment>> hits) {
        StringBuilder sb = new StringBuilder();
        appendBlock(sb, promptProperties.getPersona());
        if (hits == null || hits.isEmpty()) {
            appendBlock(sb, promptProperties.getNoContext());
            return sb.toString().trim();
        }
        appendBlock(sb, promptProperties.getRagAnswer());
        sb.append(formatHitsContext(hits)).append('\n');
        return sb.toString().trim();
    }

    private static String firstText(Map<String, Object> meta, String... keys) {
        for (String key : keys) {
            Object v = meta.get(key);
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                return String.valueOf(v);
            }
        }
        return "";
    }

    private static Map<String, Object> metaMap(TextSegment segment) {
        return segment != null && segment.metadata() != null ? segment.metadata().toMap() : Map.of();
    }

    private static void appendBlock(StringBuilder sb, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        sb.append(text.trim()).append("\n\n");
    }

    /**
     * RAG 增强结果。
     *
     * @param skipped      true 表示未使用知识库（调用方应回退旧 prompt）
     * @param systemPrompt 拼装后的 system 内容；skipped 时为 null
     * @param hitCount     检索命中条数
     */
    public record AugmentResult(boolean skipped, String systemPrompt, int hitCount) {

        public static AugmentResult inactive() {
            return new AugmentResult(true, null, 0);
        }

        public boolean used() {
            return !skipped && StringUtils.hasText(systemPrompt);
        }
    }
}
