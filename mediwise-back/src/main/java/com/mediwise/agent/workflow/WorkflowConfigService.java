package com.mediwise.agent.workflow;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.mapper.WorkflowConfigMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流草稿、发布版本与运行时配置服务。
 *
 * @author mediwise
 * @date 2026/12/22
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowConfigService {

    private final WorkflowConfigMapper configMapper;
    private final WorkflowProperties workflowProperties;
    private final AgentPromptProperties promptProperties;
    private final AgentProperties agentProperties;
    private final ObjectMapper objectMapper;

    private List<Map<String, Object>> draftNodes = new ArrayList<>();
    private int publishedVersion;

    /** 服务启动时恢复最近一次已发布配置，数据表尚未初始化时沿用 Nacos 配置。 */
    @PostConstruct
    public void restorePublished() {
        try {
            WorkflowConfigRecord published = configMapper.selectById("published");
            if (published != null) {
                publishedVersion = published.getVersion() == null ? 0 : published.getVersion();
                applyNodes(readNodes(published.getConfigJson()));
            }
            WorkflowConfigRecord draft = configMapper.selectById("draft");
            if (draft != null) {
                draftNodes = readNodes(draft.getConfigJson());
            }
        } catch (Exception e) {
            log.warn("工作流发布配置恢复失败，沿用 Nacos 配置: {}", e.getMessage());
        }
    }

    /**
     * 合并草稿配置与节点定义，同时补充版本元数据。
     *
     * @param nodes 当前代码定义的完整节点
     * @return 管理端可编辑节点列表
     */
    public synchronized List<Map<String, Object>> decorate(List<Map<String, Object>> nodes) {
        Map<String, Map<String, Object>> drafts = new LinkedHashMap<>();
        for (Map<String, Object> node : draftNodes) {
            drafts.put(String.valueOf(node.get("id")), node);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> source : nodes) {
            Map<String, Object> node = new LinkedHashMap<>(source);
            Map<String, Object> draft = drafts.get(String.valueOf(node.get("id")));
            if (draft != null) {
                copyIfPresent(draft, node, "config");
                copyIfPresent(draft, node, "prompt");
                copyIfPresent(draft, node, "position");
            }
            result.add(node);
        }
        return result;
    }

    /**
     * 保存草稿，不改变线上对话行为。
     *
     * @param nodes 完整节点及坐标
     */
    public synchronized void saveDraft(List<Map<String, Object>> nodes) {
        validateNodes(nodes);
        draftNodes = copyNodes(nodes);
        upsert("draft", draftNodes, 0);
    }

    /**
     * 发布节点配置并立即更新运行时参数。
     *
     * @param nodes 完整节点及坐标
     * @return 新版本号
     */
    public synchronized int publish(List<Map<String, Object>> nodes) {
        validateNodes(nodes);
        if (!isStorageReady()) {
            throw new IllegalStateException("配置存储表不可用，请先执行 init_ai_workflow_configs.sql");
        }
        applyNodes(nodes);
        publishedVersion++;
        draftNodes = copyNodes(nodes);
        upsert("published", nodes, publishedVersion);
        upsert("draft", draftNodes, 0);
        return publishedVersion;
    }

    /** 清空草稿覆盖，恢复当前已发布配置。 */
    public synchronized void discardDraft() {
        draftNodes = new ArrayList<>();
        try {
            configMapper.deleteById("draft");
        } catch (Exception e) {
            throw new IllegalStateException("草稿删除失败，请确认已执行 init_ai_workflow_configs.sql", e);
        }
    }

    public int getPublishedVersion() {
        return publishedVersion;
    }

    public boolean isStorageReady() {
        try {
            configMapper.selectById("published");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void applyNodes(List<Map<String, Object>> nodes) {
        for (Map<String, Object> node : nodes) {
            String id = String.valueOf(node.get("id"));
            Map<String, Object> cfg = configOf(node);
            switch (id) {
                case "router" -> {
                    workflowProperties.setRouterMinConfidence(doubleValue(cfg, "minConfidence", 0.65));
                    workflowProperties.setRouterFallbackPrompt(stringValue(cfg.get("fallbackPrompt")));
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setWorkflowRouter(prompt);
                }
                case "drug_handler" -> {
                    workflowProperties.setDrugCandidateCount(intValue(cfg, "candidateCount", 5));
                    workflowProperties.setDrugBroadMatchScore(doubleValue(cfg, "broadMatchScore", 0.75));
                    workflowProperties.setDrugNoMatchOption(stringValue(cfg.get("noMatchOption")));
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setRagAnswer(prompt);
                }
                case "drug_qdrant" -> {
                    agentProperties.getRag().setTopK(intValue(cfg, "topK", 5));
                    agentProperties.getRag().setSimilarityThreshold(doubleValue(cfg, "similarityThreshold", 0.6));
                }
                case "drug_confirm" -> {
                    workflowProperties.setDrugConfirmPrompt(stringValue(cfg.get("confirmPrompt")));
                    workflowProperties.setDrugConfirmQuickQuestion(stringValue(cfg.get("quickQuestion")));
                }
                case "drug_answer" -> {
                    workflowProperties.setDrugNotFoundReply(stringValue(cfg.get("drugNotFoundReply")));
                    applyCombinedPrompt(stringValue(node.get("prompt")));
                }
                case "health_handler" -> {
                    workflowProperties.setGuideTopics(stringValue(cfg.get("topics")));
                    workflowProperties.setHealthDurationOptions(stringValue(cfg.get("durationOptions")));
                    workflowProperties.setHealthFollowupOptions(stringValue(cfg.get("followupOptions")));
                    workflowProperties.setHealthInviteText(stringValue(cfg.get("invite")));
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setChatSystem(prompt);
                }
                case "health_topic" -> workflowProperties.setHealthTopicQuestion(stringValue(cfg.get("question")));
                case "health_clarify" -> {
                    workflowProperties.setHealthDurationQuestion(stringValue(cfg.get("question")));
                    workflowProperties.setHealthDurationOptions(stringValue(cfg.get("options")));
                }
                case "health_answer" -> {
                    agentProperties.getRag().setTopK(intValue(cfg, "topK", 5));
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setRagAnswer(prompt);
                }
                case "health_followup" -> {
                    workflowProperties.setHealthFollowupQuestion(stringValue(cfg.get("question")));
                    workflowProperties.setHealthFollowupOptions(stringValue(cfg.get("options")));
                }
                case "chitchat" -> {
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setWorkflowChitchat(prompt);
                }
                case "reminder_handler" -> {
                    workflowProperties.setReminderConfirmOption(stringValue(cfg.get("confirmOption")));
                    workflowProperties.setReminderDeleteConfirmOption(stringValue(cfg.get("deleteConfirmOption")));
                    String prompt = stringValue(node.get("prompt"));
                    if (StringUtils.hasText(prompt)) promptProperties.setWorkflowReminderSystem(prompt);
                }
                default -> {
                    // 固定执行节点没有可覆盖的运行时参数。
                }
            }
        }
    }

    private void applyCombinedPrompt(String prompt) {
        if (!StringUtils.hasText(prompt)) return;
        int separator = prompt.indexOf("\n\n");
        promptProperties.setPersona(separator >= 0 ? prompt.substring(0, separator) : prompt);
        if (separator >= 0) promptProperties.setRagAnswer(prompt.substring(separator + 2));
    }

    private void validateNodes(List<Map<String, Object>> nodes) {
        if (nodes == null || nodes.isEmpty()) throw new IllegalArgumentException("工作流节点不能为空");
        for (Map<String, Object> node : nodes) {
            if (!StringUtils.hasText(String.valueOf(node.get("id")))) {
                throw new IllegalArgumentException("节点 ID 不能为空");
            }
            Map<String, Object> cfg = configOf(node);
            validateRange(cfg, "minConfidence", 0, 1);
            validateRange(cfg, "broadMatchScore", 0, 1);
            validateRange(cfg, "similarityThreshold", 0, 1);
            if (cfg.containsKey("topK") && intValue(cfg, "topK", 1) < 1) {
                throw new IllegalArgumentException("知识库 TopK 必须大于 0");
            }
        }
    }

    private void validateRange(Map<String, Object> cfg, String key, double min, double max) {
        if (!cfg.containsKey(key)) return;
        double value = doubleValue(cfg, key, min);
        if (value < min || value > max) throw new IllegalArgumentException(key + " 必须在 0 到 1 之间");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> configOf(Map<String, Object> node) {
        Object config = node.get("config");
        return config instanceof Map ? (Map<String, Object>) config : Map.of();
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private int intValue(Map<String, Object> cfg, String key, int fallback) {
        Object value = cfg.get(key);
        return value instanceof Number n ? n.intValue() : StringUtils.hasText(stringValue(value)) ? Integer.parseInt(stringValue(value)) : fallback;
    }

    private double doubleValue(Map<String, Object> cfg, String key, double fallback) {
        Object value = cfg.get(key);
        return value instanceof Number n ? n.doubleValue() : StringUtils.hasText(stringValue(value)) ? Double.parseDouble(stringValue(value)) : fallback;
    }

    private void upsert(String key, List<Map<String, Object>> nodes, int version) {
        try {
            WorkflowConfigRecord record = new WorkflowConfigRecord();
            record.setFlowKey(key);
            record.setConfigJson(objectMapper.writeValueAsString(nodes));
            record.setVersion(version);
            record.setUpdatedBy("admin");
            record.setUpdatedAt(LocalDateTime.now());
            if (configMapper.selectById(key) == null) configMapper.insert(record);
            else configMapper.updateById(record);
        } catch (Exception e) {
            throw new IllegalStateException("配置保存失败，请确认已执行 init_ai_workflow_configs.sql", e);
        }
    }

    private List<Map<String, Object>> readNodes(String json) throws Exception {
        return objectMapper.readValue(json, new TypeReference<>() {});
    }

    private List<Map<String, Object>> copyNodes(List<Map<String, Object>> nodes) {
        return objectMapper.convertValue(nodes, new TypeReference<>() {});
    }

    private void copyIfPresent(Map<String, Object> source, Map<String, Object> target, String key) {
        if (source.containsKey(key)) target.put(key, source.get(key));
    }
}
