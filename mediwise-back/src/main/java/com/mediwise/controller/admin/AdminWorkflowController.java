package com.mediwise.controller.admin;

import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.common.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端：工作流只读画布。节点提示词、运行参数均来自当前 Nacos 绑定值。
 * <p>双轨边界：药品咨询（DRUG_CONSULT）纯走 MySQL {@code medicine_library}，不调用向量库；
 * 健康知识（HEALTH_QA）与非结构化文档检索走 LangChain4j + Qdrant RAG（可选开关）。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
@RestController
@RequestMapping("/api/admin/agent/workflow")
@RequiredArgsConstructor
public class AdminWorkflowController {

    private final WorkflowProperties workflowProperties;
    private final com.mediwise.agent.config.AgentProperties agentProperties;
    private final com.mediwise.agent.config.AgentPromptProperties promptProperties;
    private final com.mediwise.config.AiProperties aiProperties;

    /** 当前工作流只读视图：节点、连线、每步提示词、工具与向量库配置。 */
    @GetMapping("/graph")
    public R<Map<String, Object>> graph() {
        Map<String, Object> result = new LinkedHashMap<>();

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("agentName", agentProperties.getName());
        meta.put("agentEnabled", agentProperties.isEnabled());
        meta.put("readonly", true);
        meta.put("configSource", "nacos");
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
        vector.put("techStack", "LangChain4j EmbeddingModel + EmbeddingStore<TextSegment>");
        vector.put("documentStrategy", "非结构化长文本递归分块（保留 overlap），payload 含 doc_id/title/kb_type/source/chunk_index/doc_content");
        vector.put("scope", "仅服务健康问答与非结构化文档检索；药品说明咨询纯走 MySQL，不读写向量库");
        meta.put("vectorStore", vector);
        result.put("meta", meta);

        List<Map<String, Object>> nodes = new ArrayList<>();
        // 入口与路由
        nodes.add(node("start", "start", "用户提问", "App SSE /send-stream", 1, 3.4,
                "App 通过 SSE 发送用户消息（可携带 libraryId / consultMedicineId / useKnowledgeBase）；服务端加载会话与限流后进入意图路由。",
                Map.of("endpoint", "/api/app/ai-chat/send-stream", "persist", "conversation_messages + message_interactions"),
                null));
        nodes.add(node("router", "router", "意图识别模型", workflowProperties.getRouterModel() + " · JSON 输出", 2, 3.4,
                "LangChain4j ChatModel 对用户输入分类，输出 intents 多意图数组、confidence 与 drugName。低于阈值二次识别，仍低置信度则让用户点选板块；药品咨询+健康知识混合意图单独合并处理。",
                Map.of("model", workflowProperties.getRouterModel(),
                        "timeoutMs", workflowProperties.getRouterTimeoutMs(),
                        "minConfidence", workflowProperties.getRouterMinConfidence(),
                        "fallbackPrompt", workflowProperties.getRouterFallbackPrompt()),
                promptText(promptProperties.getWorkflowRouter(), "（代码内置默认路由提示词：四类意图 DRUG_CONSULT / HEALTH_QA / REMINDER_SETUP / CHITCHAT，多意图 intents + confidence + drugName）")));

        // 轨道一：药品咨询（纯 MySQL，不查 Qdrant）
        nodes.add(node("drug_handler", "agent", "药品咨询处理器", "DrugConsultHandler · 纯 MySQL", 3, 1.0,
                "只查 MySQL medicine_library，不调用也不回退 Qdrant。未给具体药名时引导输入或从药箱选择；有药名时检索候选，确认后直读最新字段；查不到直接提示暂未收录，建议咨询医生或药师。",
                Map.of("candidateCount", workflowProperties.getDrugCandidateCount(),
                        "dataSource", "MySQL medicine_library",
                        "vectorFallback", "无（纯 MySQL 轨道）",
                        "noMatchOption", workflowProperties.getDrugNoMatchOption(),
                        "drugNotFoundReply", workflowProperties.getDrugNotFoundReply()),
                null));
        nodes.add(node("drug_mysql", "db", "药品候选 MySQL 召回", "DrugKnowledgeQueryService + 名称索引", 4, 1.0,
                "先经 MedicineNameIndexService（归一化 + n-gram + 拼音）模糊召回，未命中或数量不足时回退 MedicineLibraryMapper 商品名/通用名精确与 LIKE 包含查询。status 仅是历史向量同步标记，不作为过滤条件。",
                Map.of("table", "medicine_library",
                        "indexTable", "medicine_name_index",
                        "statusFilter", "不按 status 过滤",
                        "fallbackQuery", "商品名/通用名精确 + LIKE 包含",
                        "missStrategy", "直接提示暂未收录（不查向量库）"),
                null));
        nodes.add(node("drug_confirm", "confirm", "候选确认卡片", "quick_reply · DrugState", 5, 1.0,
                "将 MySQL 候选药品列为可点选选项（附「都不是，换个药品」）；用户确认前不直接出卡片。确认状态写入 DrugState（Redis/DB）。",
                Map.of("confirmPrompt", workflowProperties.getDrugConfirmPrompt(),
                        "quickQuestion", workflowProperties.getDrugConfirmQuickQuestion()),
                null));
        nodes.add(node("drug_card", "card", "药品小卡片", "确认后直读最新行 · drug_card", 6, 1.0,
                "用户确认后通过 getDrugByName 实时直读 medicine_library 最新整行，组装卡片并下发 drug_card 事件。修改药品库后无需重入向量库，下一轮对话立即生效；若确认时已查不到该药，直接回复未收录。",
                Map.of("event", "drug_card",
                        "table", "medicine_library（实时读取）",
                        "actions", "查看说明书 / 设置用药提醒 / 加入药箱"),
                null));
        nodes.add(node("drug_answer", "llm", "药品字段约束回答", "DeepSeek 流式 · 仅 MySQL 上下文", 7, 1.0,
                "携带 MySQL 最新结构化字段与用户最初问题流式作答；skipVectorRag=true 通知 AiChatServiceImpl 跳过默认向量 RAG，保证回答只基于 MySQL 字段。正文强调严格按字段回答、不得编造剂量禁忌、遵医嘱。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议",
                        "skipVectorRag", "true（只基于 MySQL 字段）"),
                MYSQL_DRUG_ANSWER_PROMPT));

        // 轨道二：健康知识（非结构化 Qdrant RAG）
        nodes.add(node("health_handler", "agent", "健康知识问答", "HealthQaHandler 状态机", 3, 3.0,
                "引导状态机：主题选择（TOPIC）→ 持续时间澄清（CLARIFY）→ RAG 增强回答 → 追问选项（FOLLOWUP）。RAG 开启时 Handler 主动检索 Qdrant；未开启/无命中/异常时平滑回退默认健康提示词。",
                Map.of("topics", workflowProperties.getGuideTopics(),
                        "durationOptions", workflowProperties.getHealthDurationOptions(),
                        "followupOptions", workflowProperties.getHealthFollowupOptions(),
                        "invite", workflowProperties.getHealthInviteText(),
                        "ragSwitch", "mediwise.agent.rag.enabled = " + agentProperties.getRag().isEnabled()),
                promptText(promptProperties.getChatSystem(), "（健康知识回答 system 兜底）")));
        nodes.add(node("health_topic", "confirm", "主题引导", "quick_reply · TOPIC", 4, 3.0,
                "首次进入先让用户选择健康主题（如感冒发烧、肠胃不适、慢病管理等），避免模糊提问直接作答。",
                Map.of("question", workflowProperties.getHealthTopicQuestion()), null));
        nodes.add(node("health_clarify", "confirm", "持续时间澄清", "CLARIFY · 触发检索", 5, 3.0,
                "选定主题后追问持续时间，用户回复时长后以「主题 + 时长」作为检索 query 触发知识库检索。",
                Map.of("question", workflowProperties.getHealthDurationQuestion(),
                        "options", workflowProperties.getHealthDurationOptions()), null));
        nodes.add(node("health_rag", "retrieval", "Qdrant 健康知识检索", agentProperties.getRag().getCollectionName() + " · 非结构化文档", 6, 3.0,
                "通过 AgentRagChatService（LangChain4j EmbeddingModel + Qdrant EmbeddingStore）检索非结构化分块文档，按 TopK 与 cosine 相似度阈值召回，不做药名 metadata 过滤。仅服务健康问答，不参与药品说明咨询。",
                Map.of("enabled", agentProperties.getRag().isEnabled(),
                        "collection", agentProperties.getRag().getCollectionName(),
                        "topK", agentProperties.getRag().getTopK(),
                        "similarityThreshold", agentProperties.getRag().getSimilarityThreshold(),
                        "embeddingModel", agentProperties.getEmbedding().getModel(),
                        "kbScope", "健康指南 / 症状问答 / 用药指南 / PDF 说明书",
                        "emptyFallback", "未开启或无命中 → 默认健康提示词"),
                null));
        nodes.add(node("health_answer", "llm", "健康问答流式生成", "DeepSeek SSE · Handler 拼装上下文", 7, 3.0,
                "HealthQaHandler 已把命中片段或默认提示词注入 extraSystemMessages，并标记 skipVectorRag=true 防止主链路重复检索。出现警示症状明确建议就医，结尾给实用建议。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议",
                        "skipVectorRag", "true（避免重复检索）"),
                promptText(promptProperties.getRagAnswer(), "（RAG 命中片段约束提示词；未命中时使用代码内置默认健康提示词）")));
        nodes.add(node("health_followup", "confirm", "追问选项", "FOLLOWUP · 多轮引导", 8, 3.0,
                "回答结束后提供「再详细讲讲 / 换个健康问题 / 帮我设置用药提醒 / 结束咨询」。点「再详细讲讲」或自由追问时携带 topic 回到 Handler 重新检索 RAG（图中省略回环连线）；「换个健康问题」回到主题引导；「结束咨询」固定回复收尾。",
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
                "模型自主选择工具：查药箱、自动加药箱（按名称索引查药品库 MySQL）、生成时间选择卡片、生成待确认计划。",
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

        // 闲聊与直聊兜底
        nodes.add(node("chitchat", "llm", "闲聊 / 通用问答", "ChitchatHandler", 3, 7.2,
                "问候、生活闲聊和通用问题正常回答，不拒答、不强行转医疗话题。路由未命中板块（Pass）走直聊兜底时，若 useKnowledgeBase != false 且 rag.enabled=true，AiChatServiceImpl 可用 AgentRagChatService.tryAugment 做非结构化文档向量增强。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议",
                        "fallbackRag", "直聊兜底可选 tryAugment（非药品轨道）"),
                promptText(promptProperties.getWorkflowChitchat(),
                        "（闲聊提示词）")));
        nodes.add(node("end", "end", "SSE 输出与持久化", "双表 + 埋点", 9, 3.4,
                "统一 DeepSeek 协议 SSE 输出；正文写入 conversation_messages，卡片/选项写入 message_interactions，全链路写入 ai_workflow_traces。",
                Map.of("messages", "conversation_messages", "interactions", "message_interactions", "traces", "ai_workflow_traces"),
                null));
        result.put("nodes", nodes);

        List<Map<String, Object>> edges = new ArrayList<>();
        edges.add(edge("start", "router", "用户输入"));
        edges.add(edge("router", "drug_handler", "DRUG_CONSULT"));
        edges.add(edge("router", "health_handler", "HEALTH_QA"));
        edges.add(edge("router", "reminder_handler", "REMINDER_SETUP"));
        edges.add(edge("router", "chitchat", "CHITCHAT"));

        // 药品咨询：纯 MySQL 直线链路，无向量节点
        edges.add(edge("drug_handler", "drug_mysql", "药名 / 关键词"));
        edges.add(edge("drug_mysql", "drug_confirm", "MySQL 候选"));
        edges.add(edge("drug_confirm", "drug_card", "确认后直读最新行"));
        edges.add(edge("drug_card", "drug_answer", "仅 MySQL 字段上下文"));
        edges.add(edge("drug_answer", "end", "流式回答"));

        // 健康知识：RAG 可选增强链路
        edges.add(edge("health_handler", "health_topic", "首问引导"));
        edges.add(edge("health_topic", "health_clarify", "选择主题"));
        edges.add(edge("health_clarify", "health_rag", "主题 + 时长"));
        edges.add(edge("health_rag", "health_answer", "命中拼片段 / 默认兜底"));
        edges.add(edge("health_answer", "health_followup", "回答完成"));
        edges.add(edge("health_followup", "end", "结束咨询"));

        // 用药提醒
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

    private static final String MYSQL_DRUG_ANSWER_PROMPT = """
            用户已确认要咨询的药品是「{confirmed}」，其最初的问题是：「{originalQuery}」。
            以下是平台药品库（MySQL）中该药品的最新结构化说明资料：
            {detailText}（【商品名称】【通用名称】【适应症】【用法用量】【单次用量】【每日次数】【餐时】【注意事项】【禁忌】等）
            回答要求：
            1. 严格基于上述药品字段回答用户问题，不得编造资料中未出现的剂量、适应症、禁忌或相互作用；资料未覆盖的信息请如实说明，并建议咨询医生或药师。
            2. 涉及用药剂量、禁忌、特殊人群或联合用药时，明确提示遵医嘱或严格按说明书使用。
            3. 药品资料卡片已在上方展示，正文无需大段重复卡片摘要，重点解答用户最初的问题。
            """;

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
}
