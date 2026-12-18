package com.mediwise.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.mediwise.common.constant.AppConstants.LIB_STATUS_IN_KB;

/**
 * 依尼对话 RAG 增强：检索知识库并拼装 system prompt，供 {@code AiChatService} 接入。
 * <p>RAG 未启用或检索失败时返回 {@link AugmentResult#inactive()}，调用方回退旧人设直聊。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentRagChatService {

    private final AgentProperties agentProperties;
    private final AgentPromptProperties promptProperties;
    private final ObjectProvider<VectorStore> vectorStoreProvider;
    private final MedicineLibraryMapper medicineLibraryMapper;
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;

    /**
     * 尝试为用户问题做知识库增强。
     *
     * @param userQuery     用户原话
     * @param drugNameHint  可选药名（如咨询中的药品），用于过滤或强化检索 query
     * @return 增强结果；未启用/不可用/异常时 skipped=true
     */
    public AugmentResult tryAugment(String userQuery, String drugNameHint) {
        if (!agentProperties.isEnabled() || !agentProperties.getRag().isEnabled()) {
            return AugmentResult.inactive();
        }
        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStore == null) {
            log.debug("RAG VectorStore 未装配，跳过知识库增强");
            return AugmentResult.inactive();
        }
        if (!StringUtils.hasText(userQuery)) {
            return AugmentResult.inactive();
        }

        try {
            List<Document> hits = similaritySearch(vectorStore, userQuery, drugNameHint);
            String systemPrompt = buildSystemPrompt(hits);
            return new AugmentResult(false, systemPrompt, hits.size());
        } catch (Exception e) {
            // 检索失败不阻断对话：回退旧 system prompt
            log.warn("依尼知识库检索失败，回退直聊: {}", e.getMessage());
            return AugmentResult.inactive();
        }
    }

    /**
     * 检索知识库原文档（不做 prompt 拼装），供工作流判断药品是否在库、组装卡片。
     *
     * @param userQuery    用户原话
     * @param drugNameHint 可选药名
     * @return 命中文档，按相似度排序；未启用 / 异常时返回空列表
     */
    public List<Document> retrieve(String userQuery, String drugNameHint) {
        if (!agentProperties.isEnabled() || !agentProperties.getRag().isEnabled()) {
            return List.of();
        }
        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStore == null || !StringUtils.hasText(userQuery)) {
            return List.of();
        }
        try {
            return similaritySearch(vectorStore, userQuery, drugNameHint);
        } catch (Exception e) {
            log.warn("依尼知识库检索失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 按药名精确过滤检索（无命中不回退全库），供药品咨询判断「该药是否已录入知识库」。
     *
     * @param drugName 药品名称（通用名 / 商品名 / 别名）
     * @return 命中文档；未命中返回空列表
     */
    public List<Document> retrieveDrug(String drugName) {
        if (!StringUtils.hasText(drugName)) {
            return List.of();
        }
        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStore == null || !agentProperties.isEnabled() || !agentProperties.getRag().isEnabled()) {
            return List.of();
        }
        try {
            String name = escapeFilter(drugName.trim());
            return vectorStore.similaritySearch(SearchRequest.builder()
                    .query(drugName.trim())
                    .topK(1)
                    .similarityThreshold(agentProperties.getRag().getSimilarityThreshold())
                    .filterExpression("drug_name == '" + name + "' || trade_name == '" + name
                            + "' || generic_name == '" + name + "'")
                    .build());
        } catch (Exception e) {
            log.warn("依尼知识库药品检索失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 检索候选药品列表（供用户确认）：药名精确匹配优先，再补全库语义相似结果，按药品名去重。
     *
     * @param userQuery    用户原话
     * @param drugName     意图识别出的药名（可空）
     * @param limit        候选上限
     * @param broadMinScore 全库语义补充候选的最低相似度（避免未收录药名被弱语义结果顶替）
     * @return 去重后的候选文档（不同药品）
     */
    public List<Document> retrieveDrugCandidates(String userQuery, String drugName, int limit, double broadMinScore) {
        VectorStore vectorStore = vectorStoreProvider.getIfAvailable();
        if (vectorStore == null || !agentProperties.isEnabled() || !agentProperties.getRag().isEnabled()) {
            return List.of();
        }
        int topK = Math.max(1, limit);
        double threshold = agentProperties.getRag().getSimilarityThreshold();
        String query = StringUtils.hasText(drugName)
                ? drugName.trim() + " " + userQuery.trim()
                : userQuery.trim();

        Map<String, Document> byName = new LinkedHashMap<>();
        try {
            // 结构化药品索引优先：药品库中已入库药品的名称精确/包含匹配，减少向量相似度抖动
            addStructuredCandidates(byName, drugName, topK);
            if (StringUtils.hasText(drugName)) {
                String name = escapeFilter(drugName.trim());
                List<Document> filtered = vectorStore.similaritySearch(SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .similarityThreshold(threshold)
                        .filterExpression("drug_name == '" + name + "' || trade_name == '" + name
                                + "' || generic_name == '" + name + "'")
                        .build());
                addCandidates(byName, filtered);
            }
            if (byName.size() < topK) {
                List<Document> broad = vectorStore.similaritySearch(SearchRequest.builder()
                        .query(query)
                        .topK(topK * 2)
                        .similarityThreshold(threshold)
                        .build());
                if (StringUtils.hasText(drugName)) {
                    // 已明确药名时，全库结果需过相似度线或名称有交集，否则视为未收录
                    broad = broad.stream()
                            .filter(d -> (d.getScore() != null && d.getScore() >= broadMinScore)
                                    || nameOverlap(drugName, d.getMetadata()))
                            .toList();
                }
                addCandidates(byName, broad);
            }
        } catch (Exception e) {
            log.warn("依尼知识库药品候选检索失败: {}", e.getMessage());
        }
        return byName.values().stream().limit(topK).toList();
    }

    private static boolean nameOverlap(String drugName, Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        String q = drugName.trim().toLowerCase();
        for (String key : List.of("drug_name", "trade_name", "generic_name")) {
            Object v = meta.get(key);
            if (v != null) {
                String n = String.valueOf(v).trim().toLowerCase();
                if (!n.isEmpty() && (n.contains(q) || q.contains(n))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 从平台药品库查已入库药品名：先精确，再商品名/通用名包含匹配。 */
    private void addStructuredCandidates(Map<String, Document> byName, String drugName, int limit) {
        if (!StringUtils.hasText(drugName)) {
            return;
        }
        String name = drugName.trim();
        try {
            // 结构化名称索引：归一化 + n-gram + 拼音模糊召回
            List<MedicineLibrary> rows = medicineNameIndexService.search(name, limit);
            if (rows.isEmpty()) {
                // 索引未命中时回退商品名/通用名精确或包含查询
                rows = medicineLibraryMapper.selectList(
                        new LambdaQueryWrapper<MedicineLibrary>()
                                .select(MedicineLibrary::getTradeName, MedicineLibrary::getGenericName,
                                        MedicineLibrary::getStatus, MedicineLibrary::getId)
                                .eq(MedicineLibrary::getStatus, LIB_STATUS_IN_KB)
                                .and(w -> w.eq(MedicineLibrary::getTradeName, name)
                                        .or().eq(MedicineLibrary::getGenericName, name)
                                        .or().like(MedicineLibrary::getTradeName, name)
                                        .or().like(MedicineLibrary::getGenericName, name))
                                .last("limit " + Math.max(1, limit)));
            }
            for (MedicineLibrary row : rows) {
                Map<String, Object> meta = new HashMap<>();
                String trade = row.getTradeName() == null ? "" : row.getTradeName().trim();
                String generic = row.getGenericName() == null ? "" : row.getGenericName().trim();
                meta.put("drug_name", StringUtils.hasText(trade) ? trade : generic);
                meta.put("trade_name", trade);
                meta.put("generic_name", generic);
                meta.put("library_id", String.valueOf(row.getId()));
                addCandidates(byName, List.of(new Document("", meta)));
            }
        } catch (Exception e) {
            log.warn("依尼药品结构化索引检索失败: {}", e.getMessage());
        }
    }

    private static void addCandidates(Map<String, Document> byName, List<Document> docs) {
        if (docs == null) {
            return;
        }
        for (Document doc : docs) {
            Map<String, Object> meta = doc.getMetadata() != null ? doc.getMetadata() : Map.of();
            Object n = meta.get("drug_name");
            if (n == null || !StringUtils.hasText(String.valueOf(n))) {
                n = meta.get("trade_name");
            }
            String key = n != null ? String.valueOf(n).trim() : String.valueOf(doc.getId());
            byName.putIfAbsent(key, doc);
        }
    }

    private List<Document> similaritySearch(VectorStore vectorStore, String userQuery, String drugNameHint) {
        AgentProperties.Rag rag = agentProperties.getRag();
        // 有明确药名时拼进 query，提高命中；过滤表达式过严（名称不完全一致）时仍可靠语义检索
        String query = StringUtils.hasText(drugNameHint)
                ? drugNameHint.trim() + " " + userQuery.trim()
                : userQuery.trim();

        SearchRequest.Builder builder = SearchRequest.builder()
                .query(query)
                .topK(Math.max(1, rag.getTopK()))
                .similarityThreshold(rag.getSimilarityThreshold());

        if (StringUtils.hasText(drugNameHint)) {
            String name = escapeFilter(drugNameHint.trim());
            builder.filterExpression(
                    "drug_name == '" + name + "' || trade_name == '" + name + "' || generic_name == '" + name + "'");
            List<Document> filtered = vectorStore.similaritySearch(builder.build());
            if (!filtered.isEmpty()) {
                return filtered;
            }
            // 药名 metadata 对不上时退回无过滤检索，避免「有库却 retrieve 空」
            log.debug("按药名过滤无命中，退回全库检索: drug={}", drugNameHint);
        }

        return vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(Math.max(1, rag.getTopK()))
                .similarityThreshold(rag.getSimilarityThreshold())
                .build());
    }

    private String buildSystemPrompt(List<Document> hits) {
        StringBuilder sb = new StringBuilder();
        appendBlock(sb, promptProperties.getPersona());

        if (hits == null || hits.isEmpty()) {
            appendBlock(sb, promptProperties.getNoContext());
            return sb.toString().trim();
        }

        appendBlock(sb, promptProperties.getRagAnswer());
        sb.append("【知识库检索结果】\n");
        int i = 1;
        for (Document doc : hits) {
            Map<String, Object> meta = doc.getMetadata() != null ? doc.getMetadata() : Map.of();
            String drug = meta.get("drug_name") != null ? String.valueOf(meta.get("drug_name")) : "";
            String section = meta.get("section") != null ? String.valueOf(meta.get("section")) : "";
            Double score = doc.getScore();
            sb.append('[').append(i++).append(']');
            if (StringUtils.hasText(drug)) {
                sb.append(" 药名=").append(drug);
            }
            if (StringUtils.hasText(section)) {
                sb.append(" 章节=").append(section);
            }
            if (score != null) {
                sb.append(String.format(" 相似度=%.3f", score));
            }
            sb.append('\n');
            sb.append(doc.getText() != null ? doc.getText().trim() : "").append("\n\n");
        }
        return sb.toString().trim();
    }

    private static void appendBlock(StringBuilder sb, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        sb.append(text.trim()).append("\n\n");
    }

    private static String escapeFilter(String raw) {
        return raw.replace("\\", "\\\\").replace("'", "\\'");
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
