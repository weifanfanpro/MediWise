package com.mediwise.controller.admin;

import com.mediwise.agent.workflow.WorkflowConfigService;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowTraceService;
import com.mediwise.common.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端：工作流指标、可视化配置草稿与发布。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@RestController
@RequestMapping("/api/admin/agent/workflow")
@RequiredArgsConstructor
public class AdminWorkflowController {

    private final WorkflowTraceService traceService;
    private final WorkflowProperties workflowProperties;
    private final WorkflowConfigService configService;
    private final com.mediwise.agent.config.AgentProperties agentProperties;
    private final com.mediwise.agent.config.AgentPromptProperties promptProperties;
    private final com.mediwise.config.AiProperties aiProperties;

    /** 最近 N 天埋点汇总：意图分布、路由耗时、候选确认率、工具成功率。 */
    @GetMapping("/metrics")
    public R<Map<String, Object>> metrics(@RequestParam(defaultValue = "7") int days) {
        return R.ok(traceService.metrics(days));
    }

    /** 当前工作流草稿：节点、连线、每步提示词、工具与向量库配置。 */
    @GetMapping("/graph")
    public R<Map<String, Object>> graph() {
        Map<String, Object> result = new LinkedHashMap<>();

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("agentName", agentProperties.getName());
        meta.put("agentEnabled", agentProperties.isEnabled());
        meta.put("version", configService.getPublishedVersion());
        meta.put("storageReady", configService.isStorageReady());
        Map<String, Object> vector = new LinkedHashMap<>();
        vector.put("enabled", agentProperties.getRag().isEnabled());
        vector.put("provider", "Qdrant");
        vector.put("host", agentProperties.getQdrant().getHost() + ":" + agentProperties.getQdrant().getHttpPort());
        vector.put("collection", agentProperties.getRag().getCollectionName());
        vector.put("embeddingProvider", agentProperties.getEmbedding().getProvider());
        vector.put("embeddingModel", agentProperties.getEmbedding().getModel());
        vector.put("dimensions", agentProperties.getEmbedding().getDimensions());
        vector.put("topK", agentProperties.getRag().getTopK());
        vector.put("similarityThreshold", agentProperties.getRag().getSimilarityThreshold());
        vector.put("documentStrategy", "整药一条向量（不切分），payload 含药名/说明书字段/library_id");
        meta.put("vectorStore", vector);
        result.put("meta", meta);

        List<Map<String, Object>> nodes = new java.util.ArrayList<>();
        // 入口与路由
        nodes.add(node("start", "start", "用户提问", "App SSE /send-stream", 1, 3,
                "App 通过 SSE 发送用户消息；服务端加载会话，进入意图路由。",
                Map.of("endpoint", "/api/app/ai-chat/send-stream", "persist", "conversation_messages + message_interactions"),
                null));
        nodes.add(node("router", "router", "意图识别模型", "deepseek-flash · JSON 输出", 2, 3,
                "LangChain4j ChatModel 对用户输入分类，输出 intents 多意图数组、confidence 置信度与 drugName。低于阈值会二次分类；仍低置信度则让用户选择板块。",
                Map.of("model", workflowProperties.getRouterModel(),
                        "timeoutMs", workflowProperties.getRouterTimeoutMs(),
                        "minConfidence", workflowProperties.getRouterMinConfidence(),
                        "fallbackPrompt", workflowProperties.getRouterFallbackPrompt()),
                promptText(promptProperties.getWorkflowRouter(), "（代码内置默认路由提示词：四类意图 DRUG_CONSULT / HEALTH_QA / REMINDER_SETUP / CHITCHAT，多意图 intents + confidence + drugName）")));

        // 药品咨询
        nodes.add(node("drug_handler", "agent", "药品咨询处理器", "DrugConsultHandler", 3, 1,
                "只回答已审核录入知识库的药品。先做结构化名称索引召回，再向量补充，返回候选让用户确认。",
                Map.of("candidateCount", workflowProperties.getDrugCandidateCount(),
                        "broadMatchScore", workflowProperties.getDrugBroadMatchScore(),
                        "noMatchOption", workflowProperties.getDrugNoMatchOption()),
                promptText(promptProperties.getRagAnswer(), "（RAG 回答约束）")));
        nodes.add(node("drug_index", "retrieval", "药品名结构化索引", "medicine_name_index", 4, 0,
                "归一化商品名/通用名/去剂型变体，生成 n-gram token、全拼、拼音首字母；支持「999感冒灵」模糊匹配「999复方感冒灵颗粒」。",
                Map.of("table", "medicine_library + medicine_name_index", "statusFilter", "in_kb", "normalize", "去空格/标点/剂型后缀 + token + 拼音"),
                null));
        nodes.add(node("drug_qdrant", "retrieval", "Qdrant 知识库检索", agentProperties.getRag().getCollectionName(), 4, 1,
                "按药名 metadata 过滤检索说明书向量；未命中时可降级全库语义召回。",
                Map.of("collection", agentProperties.getRag().getCollectionName(),
                        "topK", agentProperties.getRag().getTopK(),
                        "similarityThreshold", agentProperties.getRag().getSimilarityThreshold(),
                        "embeddingModel", agentProperties.getEmbedding().getModel()),
                null));
        nodes.add(node("drug_confirm", "confirm", "候选确认卡片", "quick_reply 多候选", 5, 1,
                "将召回药品列成可点选选项，用户确认前不直接出卡片/回答；都不匹配可重新输入或从药箱选择。",
                Map.of("confirmPrompt", workflowProperties.getDrugConfirmPrompt(),
                        "quickQuestion", workflowProperties.getDrugConfirmQuickQuestion()),
                null));
        nodes.add(node("drug_card", "card", "药品小卡片", "drug_card 事件", 6, 0,
                "展示药品名称、商品名/通用名、审核标识、资料摘要、完整说明书展开、设置提醒/加入药箱动作。",
                Map.of("event", "drug_card", "actions", "查看说明书 / 设置用药提醒 / 加入药箱"),
                null));
        nodes.add(node("drug_answer", "llm", "药品 RAG 流式回答", "drug_card 后正文", 6, 1,
                "携带药品说明书片段流式回答最初问题。卡片已展示的字段正文不复述，只补充卡片未覆盖内容。",
                Map.of("model", agentProperties.getRag().isEnabled() ? "DeepSeek RAG" : "fallback chat",
                        "stream", "SSE DeepSeek 协议", "drugNotFoundReply", workflowProperties.getDrugNotFoundReply()),
                promptText(promptProperties.getPersona(), "（依尼人设）") + "\n\n" + promptText(promptProperties.getRagAnswer(), "（RAG 回答约束）")));

        // 健康知识
        nodes.add(node("health_handler", "agent", "健康知识问答", "HealthQaHandler 状态机", 3, 3,
                "四步引导：主题选择 → 持续时间澄清 → 知识库回答 → 追问选项；追问可继续、换主题、转提醒或结束。",
                Map.of("topics", workflowProperties.getGuideTopics(),
                        "durationOptions", workflowProperties.getHealthDurationOptions(),
                        "followupOptions", workflowProperties.getHealthFollowupOptions(),
                        "invite", workflowProperties.getHealthInviteText()),
                promptText(promptProperties.getChatSystem(), "（健康知识回答 system 兜底）")));
        nodes.add(node("health_topic", "confirm", "主题引导", "quick_reply", 4, 2.4,
                "首次进入先让用户选择健康主题，避免模糊提问直接给出不准确回答。",
                Map.of("question", workflowProperties.getHealthTopicQuestion()), null));
        nodes.add(node("health_clarify", "confirm", "持续时间澄清", "多轮追问", 5, 2.4,
                "选定主题后追问持续时间，把主题 + 时长注入回答上下文。",
                Map.of("question", workflowProperties.getHealthDurationQuestion(),
                        "options", workflowProperties.getHealthDurationOptions()), null));
        nodes.add(node("health_answer", "llm", "知识库回答", "SSE 流式", 6, 2.4,
                "结合健康主题与持续时间，调用 DeepSeek 流式回答；必要时建议就医。",
                Map.of("vectorStore", agentProperties.getRag().getCollectionName(),
                        "topK", agentProperties.getRag().getTopK()),
                promptText(promptProperties.getRagAnswer(), "（RAG 回答约束）")));
        nodes.add(node("health_followup", "confirm", "追问选项", "quick_reply", 7, 2.4,
                "回答结束后提供「再详细讲讲 / 换个健康问题 / 帮我设置用药提醒 / 结束咨询」。",
                Map.of("question", workflowProperties.getHealthFollowupQuestion(),
                        "options", workflowProperties.getHealthFollowupOptions()), null));

        // 用药提醒
        nodes.add(node("reminder_handler", "agent", "用药提醒设置", "ReminderSetupHandler", 3, 5,
                "LangChain4j AI Service + 工具循环，多轮收集药品、时间、剂量、重复规则，创建前必须二次确认。",
                Map.of("agentModel", aiProperties.getDeepseekModel(),
                        "confirmOption", workflowProperties.getReminderConfirmOption(),
                        "deleteConfirmOption", workflowProperties.getReminderDeleteConfirmOption()),
                promptText(promptProperties.getWorkflowReminderSystem(),
                        "（代码内置提醒专员提示词：listMedicines → addMedicineFromLibrary → suggestReminderTimes → proposeReminderPlan → createReminderPlan；查询/修改/删除闭环）")));
        nodes.add(node("reminder_agent", "tool", "工具 Agent 循环", "LangChain4j AiServices", 4, 5,
                "模型自主选择工具：查药箱、自动加药箱、生成时间选择卡片、生成待确认计划。",
                Map.of("tools", "listMedicines / addMedicineFromLibrary / suggestReminderTimes / proposeReminderPlan / createReminderPlan / listReminders / proposeDeleteReminder / deleteReminder",
                        "mcp", "未接入外部 MCP 服务"),
                null));
        nodes.add(node("reminder_times", "confirm", "时间选择卡片", "REMINDER_TIME_PICK", 5, 4.4,
                "按每日次数生成多套时间方案 + 自定义输入，避免让用户纯打字输入时间。",
                Map.of("options", "每日1~4次预设时段方案 + 自定义时间"), null));
        nodes.add(node("reminder_confirm", "confirm", "创建/修改确认卡片", "REMINDER_PLAN_CONFIRM", 5, 5.4,
                "展示药品、次数、时间、剂量、重复规则、餐时；用户确认后才真正写入提醒。",
                Map.of("confirmPrompt", "确认无误后立即创建；可重新填写或取消"), null));
        nodes.add(node("reminder_exec", "action", "提醒创建/删除 API", "ReminderService", 6, 5,
                "确认后调用 ReminderService.createPlan / delete 落库；删除前必须经过删除确认卡片。",
                Map.of("api", "ReminderService.createPlan / delete", "autoAddMedicine", "addMedicineFromLibrary"), null));
        nodes.add(node("reminder_delete", "confirm", "删除确认卡片", "REMINDER_DELETE_CONFIRM", 6, 6,
                "删除提醒前先展示要删除的药品和时间，用户确认后执行。",
                Map.of("options", workflowProperties.getReminderDeleteConfirmOption() + " / " + workflowProperties.getReminderDeleteCancelOption()), null));

        // 闲聊
        nodes.add(node("chitchat", "llm", "闲聊 / 通用问答", "ChitchatHandler", 3, 7,
                "问候、生活闲聊和通用问题正常回答，不拒答、不强行转医疗话题；只有用户主动咨询用药/健康时才给专业建议。",
                Map.of("stream", "SSE DeepSeek 协议"),
                "用户正在进行日常闲聊或通用问答。请以依尼的身份自然、友好地回应，可以聊生活、情绪、常识或一般知识，不需要拒答，也不需要强行转到医疗话题。回答简洁口语化；只有用户主动咨询用药或健康问题时，才提供相应专业建议。"));
        nodes.add(node("end", "end", "SSE 输出与持久化", "双表 + 埋点", 8, 3,
                "统一 DeepSeek 协议 SSE 输出；正文写入 conversation_messages，卡片/选项写入 message_interactions，全链路写入 ai_workflow_traces。",
                Map.of("messages", "conversation_messages", "interactions", "message_interactions", "traces", "ai_workflow_traces"),
                null));
        result.put("nodes", configService.decorate(nodes));

        List<Map<String, Object>> edges = new java.util.ArrayList<>();
        edges.add(edge("start", "router", "用户输入"));
        edges.add(edge("router", "drug_handler", "DRUG_CONSULT"));
        edges.add(edge("router", "health_handler", "HEALTH_QA"));
        edges.add(edge("router", "reminder_handler", "REMINDER_SETUP"));
        edges.add(edge("router", "chitchat", "CHITCHAT"));
        edges.add(edge("drug_handler", "drug_index", "结构化召回"));
        edges.add(edge("drug_handler", "drug_qdrant", "语义候选"));
        edges.add(edge("drug_index", "drug_confirm", "候选列表"));
        edges.add(edge("drug_qdrant", "drug_confirm", "候选列表"));
        edges.add(edge("drug_confirm", "drug_card", "用户确认"));
        edges.add(edge("drug_card", "drug_answer", "携带最初问题"));
        edges.add(edge("drug_answer", "end", "完成"));
        edges.add(edge("health_handler", "health_topic", "首问"));
        edges.add(edge("health_topic", "health_clarify", "选择主题"));
        edges.add(edge("health_clarify", "health_answer", "主题+时长"));
        edges.add(edge("health_answer", "health_followup", "回答完成"));
        edges.add(edge("health_followup", "end", "结束/继续"));
        edges.add(edge("reminder_handler", "reminder_agent", "工具循环"));
        edges.add(edge("reminder_agent", "reminder_times", "时间选择"));
        edges.add(edge("reminder_times", "reminder_confirm", "计划确认"));
        edges.add(edge("reminder_agent", "reminder_confirm", "计划生成"));
        edges.add(edge("reminder_confirm", "reminder_exec", "用户确认"));
        edges.add(edge("reminder_agent", "reminder_delete", "删除意图"));
        edges.add(edge("reminder_delete", "reminder_exec", "用户确认删除"));
        edges.add(edge("reminder_exec", "end", "完成"));
        edges.add(edge("chitchat", "end", "流式回答"));
        result.put("edges", edges);
        return R.ok(result);
    }

    /**
     * 保存工作流草稿。
     *
     * @param body 包含完整节点列表的请求体
     * @return 保存结果
     */
    @PutMapping("/draft")
    public R<Map<String, Object>> saveDraft(@RequestBody Map<String, Object> body) {
        configService.saveDraft(nodesOf(body));
        return R.ok(Map.of("saved", true));
    }

    /**
     * 发布当前节点配置，运行时立即采用新参数。
     *
     * @param body 包含完整节点列表的请求体
     * @return 新版本号
     */
    @PostMapping("/publish")
    public R<Map<String, Object>> publish(@RequestBody Map<String, Object> body) {
        int version = configService.publish(nodesOf(body));
        return R.ok(Map.of("version", version));
    }

    /**
     * 放弃草稿并恢复为当前发布版本。
     *
     * @return 操作结果
     */
    @PostMapping("/draft/discard")
    public R<Map<String, Object>> discardDraft() {
        configService.discardDraft();
        return R.ok(Map.of("discarded", true));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> nodesOf(Map<String, Object> body) {
        Object nodes = body.get("nodes");
        if (!(nodes instanceof List)) throw new IllegalArgumentException("nodes 必须为数组");
        return (List<Map<String, Object>>) nodes;
    }

    private Map<String, Object> node(String id, String type, String title, String subtitle,
                                     double col, double row, String description,
                                     Map<String, Object> config, String prompt) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("id", id);
        n.put("type", type);
        n.put("title", title);
        n.put("subtitle", subtitle);
        n.put("col", col);
        n.put("row", row);
        n.put("description", description);
        n.put("config", config);
        n.put("prompt", prompt);
        return n;
    }

    private Map<String, Object> edge(String source, String target, String label) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("source", source);
        e.put("target", target);
        e.put("label", label);
        return e;
    }

    private String promptText(String configured, String fallbackHint) {
        return configured != null && !configured.isBlank() ? configured : fallbackHint;
    }

    /** 当前生效的工作流配置（来源 Nacos mediwise-agent.yaml）。 */
    @GetMapping("/config")
    public R<Map<String, Object>> config() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("enabled", workflowProperties.isEnabled());
        cfg.put("routerModel", workflowProperties.getRouterModel());
        cfg.put("routerTimeoutMs", workflowProperties.getRouterTimeoutMs());
        cfg.put("stateStore", workflowProperties.getStateStore());
        cfg.put("guideStateTtlMinutes", workflowProperties.getGuideStateTtlMinutes());
        cfg.put("drugCandidateCount", workflowProperties.getDrugCandidateCount());
        cfg.put("drugBroadMatchScore", workflowProperties.getDrugBroadMatchScore());
        cfg.put("drugConfirmPrompt", workflowProperties.getDrugConfirmPrompt());
        cfg.put("drugConfirmQuickQuestion", workflowProperties.getDrugConfirmQuickQuestion());
        cfg.put("drugNoMatchOption", workflowProperties.getDrugNoMatchOption());
        cfg.put("drugNotFoundReply", workflowProperties.getDrugNotFoundReply());
        cfg.put("guideTopics", workflowProperties.getGuideTopics());
        cfg.put("healthInviteText", workflowProperties.getHealthInviteText());
        cfg.put("healthTopicQuestion", workflowProperties.getHealthTopicQuestion());
        cfg.put("healthDurationQuestion", workflowProperties.getHealthDurationQuestion());
        cfg.put("healthDurationOptions", workflowProperties.getHealthDurationOptions());
        cfg.put("healthFollowupQuestion", workflowProperties.getHealthFollowupQuestion());
        cfg.put("healthFollowupOptions", workflowProperties.getHealthFollowupOptions());
        cfg.put("reminderConfirmOption", workflowProperties.getReminderConfirmOption());
        cfg.put("reminderReeditOption", workflowProperties.getReminderReeditOption());
        cfg.put("reminderCancelOption", workflowProperties.getReminderCancelOption());
        cfg.put("reminderDeleteConfirmOption", workflowProperties.getReminderDeleteConfirmOption());
        cfg.put("reminderDeleteCancelOption", workflowProperties.getReminderDeleteCancelOption());
        cfg.put("routerMinConfidence", workflowProperties.getRouterMinConfidence());
        cfg.put("routerFallbackPrompt", workflowProperties.getRouterFallbackPrompt());
        return R.ok(cfg);
    }
}
