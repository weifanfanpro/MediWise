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
 * 非结构化健康知识检索（可选 RAG）：基于 LangChain4j + Qdrant 面向健康科普、症状咨询类向量分块做语义检索与 prompt 拼装。
 * <p>边界：结构化药品说明咨询与说明书 PDF 剂量细节只走 MySQL（{@code DrugKnowledgeQueryService}），本服务已排除 {@code drug_label_pdf}；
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

    /**
     * 健康科普与症状问答检索白名单（仅 health_guide / symptom_qa）。
     * <p>边界修正：排除 {@code drug_label_pdf} 说明书 PDF 分块——说明书含具体药品剂量，健康科普检索若混入会绕过纯 MySQL 药品审核轨道；
     * 具体药品剂量问题统一由药品咨询链路与药箱审核规则承接。</p>
     */
    private static final Filter NON_STRUCTURED_KB_FILTER =
            metadataKey("kb_type").isEqualTo("health_guide")
                    .or(metadataKey("kb_type").isEqualTo("symptom_qa"));

    /** 单条检索片段正文拼入提示词的最大字符数，防止未按标准切分的老长文档单块撑爆上下文 */
    private static final int MAX_CHUNK_CHARS = 1500;

    /** 单次检索上下文（所有片段合计）拼入提示词的最大总字符预算，超预算时不再追加后续片段 */
    private static final int MAX_CONTEXT_CHARS = 4500;

    /** Agent 总开关与 RAG 阈值/topK 配置。 */
    private final AgentProperties agentProperties;

    /** 人设与 RAG 回答约束等提示词模板。 */
    private final AgentPromptProperties promptProperties;

    /** 向量存储提供者；RAG 未启用或向量库未装配时可能无实例。 */
    private final ObjectProvider<EmbeddingStore<TextSegment>> embeddingStoreProvider;

    /** Embedding 模型提供者；RAG 未启用或未配置时可能无实例。 */
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    /**
     * 尝试为非结构化问答做知识库语义增强（含人设与 RAG 约束的完整 system prompt）。
     * <p>遵循 LangChain4j {@code DefaultContentInjector} 的「contents 为空不注入」原则：向量库零命中、未启用或异常时
     * 返回 {@code inactive()}（skipped=true），由主链路回退正常对话提示词；绝不把「知识库未检索到资料」提示塞给闲聊或通用问答。</p>
     *
     * @param userQuery   检索用独立查询（建议已结合上下文消解指代）
     * @param contextHint 可选上下文提示词（拼入检索 query，不做 metadata 过滤）
     * @return 增强结果；零命中 / 未启用 / 不可用 / 异常时 skipped=true
     */
    public AugmentResult tryAugment(String userQuery, String contextHint) {
        if (!isAvailable() || !StringUtils.hasText(userQuery)) {
            return AugmentResult.inactive();
        }
        try {
            List<EmbeddingMatch<TextSegment>> hits = similaritySearch(userQuery, contextHint);
            if (hits == null || hits.isEmpty()) {
                return AugmentResult.inactive();
            }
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
    /** 当前线程最近一次 retrieve 的异常原因（ThreadLocal 与同步调用线程绑定，读取后即刻清除防泄漏） */
    private final ThreadLocal<String> lastRetrieveError = new ThreadLocal<>();

    /**
     * 读取并清除当前线程最近一次检索的异常原因。
     *
     * @return 异常信息字符串；上一次检索成功（含零命中）或 RAG 未启用时返回 null
     */
    public String consumeLastRetrieveError() {
        String err = lastRetrieveError.get();
        lastRetrieveError.remove();
        return err;
    }

    public List<EmbeddingMatch<TextSegment>> retrieve(String userQuery, String contextHint) {
        lastRetrieveError.remove();
        if (!isAvailable() || !StringUtils.hasText(userQuery)) {
            return List.of();
        }
        try {
            return similaritySearch(userQuery, contextHint);
        } catch (Exception e) {
            lastRetrieveError.set(String.valueOf(e.getMessage()));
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
        int usedChars = 0;
        for (EmbeddingMatch<TextSegment> match : hits) {
            if (usedChars >= MAX_CONTEXT_CHARS) {
                break;
            }
            TextSegment segment = match.embedded();
            Map<String, Object> meta = metaMap(segment);
            // 标题优先取 title，兼容历史药品向量中的 drug_name / trade_name 字段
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
            String body = segment != null && segment.text() != null ? segment.text().trim() : "";
            int budgetLeft = MAX_CONTEXT_CHARS - usedChars;
            int maxTake = Math.min(MAX_CHUNK_CHARS, Math.max(0, budgetLeft));
            if (body.length() > maxTake) {
                body = body.substring(0, maxTake) + "…";
            }
            sb.append(body).append("\n\n");
            usedChars += body.length();
        }
        return sb.toString().trim();
    }

    /**
     * 判断 RAG 是否可用（用于外部调用前快速判断）。
     *
     * @return true 表示 Agent 总开关与 RAG 开关均已开启
     */
    public boolean isRagEnabled() {
        return isAvailable();
    }

    /**
     * 判断 Agent 总开关与 RAG 开关是否同时开启。
     *
     * @return 同时开启返回 true
     */
    private boolean isAvailable() {
        return agentProperties.isEnabled() && agentProperties.getRag().isEnabled();
    }

    /**
     * 执行非结构化知识库向量检索（不做异常兜底，由上层调用方捕获并降级）。
     * 若 contextHint 非空则拼在检索 query 前部；若向量存储或模型 Bean 未装配则返回空列表。
     *
     * @param userQuery   用户检索问题
     * @param contextHint 可选上下文提示（拼入检索 query）
     * @return 命中的向量匹配列表，无命中或依赖未装配时返回空列表
     */
    private List<EmbeddingMatch<TextSegment>> similaritySearch(String userQuery, String contextHint) {
        AgentProperties.Rag rag = agentProperties.getRag();
        String query = StringUtils.hasText(contextHint)
                ? contextHint.trim() + " " + userQuery.trim()
                : userQuery.trim();
        if (query.length() > 600) {
            query = query.substring(query.length() - 600);
        }

        EmbeddingStore<TextSegment> store = embeddingStoreProvider.getIfAvailable();
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        // 向量库或模型未装配（如 RAG 开启但 Bean 初始化失败）时按未命中降级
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

    /**
     * 拼装完整 system prompt：人设 +（RAG 回答约束与检索片段上下文，或无命中兜底说明）。
     *
     * @param hits 检索命中的向量匹配项，可为空或空列表
     * @return 拼接并去除首尾空白后的 system 文本
     */
    private String buildSystemPrompt(List<EmbeddingMatch<TextSegment>> hits) {
        StringBuilder sb = new StringBuilder();
        appendBlock(sb, promptProperties.getPersona());
        appendBlock(sb, promptProperties.getRagAnswer());
        sb.append(formatHitsContext(hits)).append('\n');
        return sb.toString().trim();
    }

    /**
     * 按给定键顺序取元数据中的首个非空白值。
     *
     * @param meta 元数据键值对
     * @param keys 候选键名，按优先级排列
     * @return 首个非空白值的字符串形式；均未命中返回空字符串
     */
    private static String firstText(Map<String, Object> meta, String... keys) {
        for (String key : keys) {
            Object v = meta.get(key);
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                return String.valueOf(v);
            }
        }
        return "";
    }

    /**
     * 安全提取 TextSegment 的元数据 Map。
     *
     * @param segment 文本片段，可为 null
     * @return 元数据 Map；segment 或 metadata 为 null 时返回空 Map
     */
    private static Map<String, Object> metaMap(TextSegment segment) {
        return segment != null && segment.metadata() != null ? segment.metadata().toMap() : Map.of();
    }

    /**
     * 向 StringBuilder 追加非空白文本块并补两个换行（段落分隔），空白文本直接忽略。
     *
     * @param sb   目标 StringBuilder
     * @param text 待追加的文本块，可为 null 或空白
     */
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
     * @author mediwise
     * @date 2026/12/29
     */
    public record AugmentResult(boolean skipped, String systemPrompt, int hitCount) {

        /**
         * 构造未启用知识库增强的降级结果。
         *
         * @return skipped=true、systemPrompt=null、hitCount=0 的结果
         */
        public static AugmentResult inactive() {
            return new AugmentResult(true, null, 0);
        }

        /**
         * 判断本次增强是否实际产出了可用的 system prompt。
         *
         * @return 未跳过且 systemPrompt 非空白时返回 true
         */
        public boolean used() {
            return !skipped && StringUtils.hasText(systemPrompt);
        }
    }
}
