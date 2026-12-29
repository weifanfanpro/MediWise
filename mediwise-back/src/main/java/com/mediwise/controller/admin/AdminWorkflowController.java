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

    /** 工作流运行参数配置（模型、超时、候选数、引导文案等，绑定自 Nacos） */
    private final WorkflowProperties workflowProperties;
    /** Agent 总开关、RAG 与 Qdrant、Embedding 配置 */
    private final com.mediwise.agent.config.AgentProperties agentProperties;
    /** 各业务提示词配置（未配置时回退为代码内置默认提示词或说明） */
    private final com.mediwise.agent.config.AgentPromptProperties promptProperties;
    /** 模型接入配置（DeepSeek 模型名等） */
    private final com.mediwise.config.AiProperties aiProperties;

    /**
     * 当前工作流只读视图：节点、连线、每步提示词、工具与向量库配置。
     * <p>不执行任何工作流逻辑，也不写库；仅把当前生效的 Nacos 配置组装为画布展示所需的 meta / nodes / edges 结构。</p>
     *
     * @return {@code data} 含 {@code meta}（Agent 开关、RAG/向量库与 Embedding 配置、只读标识）、
     *         {@code nodes}（各节点位置 col/row、说明、运行参数与提示词）、{@code edges}（节点连线及流转条件）
     */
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
        vector.put("scope", "面向健康问答与非结构化文档的语义检索");
        meta.put("vectorStore", vector);
        result.put("meta", meta);

        List<Map<String, Object>> nodes = new ArrayList<>();
        // 入口与路由
        nodes.add(node("start", "start", "用户提问", "App SSE /send-stream", 1, 3.4,
                "App 通过 SSE 发送用户消息（可携带 libraryId / consultMedicineId / useKnowledgeBase）；服务端加载会话与限流后进入意图路由。",
                Map.of("endpoint", "/api/app/ai-chat/send-stream", "persist", "conversation_messages + message_interactions"),
                null));
        nodes.add(node("router", "router", "意图识别模型", workflowProperties.getRouterModel() + " · JSON 输出", 2, 3.4,
                "LangChain4j ChatModel 对用户输入进行意图分类：药品咨询（DRUG_CONSULT）、健康知识（HEALTH_QA）、用药提醒（REMINDER_SETUP）、通用对话（CHITCHAT）。支持置信度阈值控制与低置信度板块选择引导，混合意图合并处理。",
                Map.of("model", workflowProperties.getRouterModel(),
                        "timeoutMs", workflowProperties.getRouterTimeoutMs(),
                        "minConfidence", workflowProperties.getRouterMinConfidence(),
                        "fallbackPrompt", workflowProperties.getRouterFallbackPrompt()),
                promptText(promptProperties.getWorkflowRouter(), "（代码内置默认路由提示词：四类意图 DRUG_CONSULT / HEALTH_QA / REMINDER_SETUP / CHITCHAT，多意图 intents + confidence + drugName）")));

        // 药品咨询分支
        nodes.add(node("drug_handler", "agent", "药品咨询处理器", "DrugConsultHandler", 3, 1.0,
                "负责药品说明咨询：未识别出具体药名时引导用户输入药名或从药箱选择；识别到药名后检索候选药品供用户确认，确认后基于药品资料回答最初问题；药品库中未收录时直接回复未收录提示并建议咨询医生或药师。",
                Map.of("candidateCount", workflowProperties.getDrugCandidateCount(),
                        "dataSource", "medicine_library",
                        "noMatchOption", workflowProperties.getDrugNoMatchOption(),
                        "drugNotFoundReply", workflowProperties.getDrugNotFoundReply()),
                null));
        nodes.add(node("drug_mysql", "db", "药品候选查询", "药品名索引 + medicine_library", 4, 1.0,
                "按归一化名称、n-gram 分词与拼音首字母/全拼匹配候选药品名称，并结合商品名、通用名的精确与包含查询补充候选，按匹配程度返回候选药品列表。",
                Map.of("table", "medicine_library",
                        "indexTable", "medicine_name_index",
                        "fallbackQuery", "商品名/通用名精确与 LIKE 包含查询",
                        "missStrategy", "返回空候选，提示暂未收录"),
                null));
        nodes.add(node("drug_confirm", "confirm", "候选确认卡片", "quick_reply · DrugState", 5, 1.0,
                "将候选药品名称以可点选选项展示给用户确认，并提供「都不是，换个药品」入口重新收集药名；确认进度保存在会话 DrugState 中。",
                Map.of("confirmPrompt", workflowProperties.getDrugConfirmPrompt(),
                        "quickQuestion", workflowProperties.getDrugConfirmQuickQuestion()),
                null));
        nodes.add(node("drug_card", "card", "药品信息卡片", "drug_card 事件", 6, 1.0,
                "用户确认药品后读取 medicine_library 中该药品的最新字段，组装药品信息卡片并下发 drug_card 事件，同时整理结构化字段文本作为后续回答的上下文。",
                Map.of("event", "drug_card",
                        "table", "medicine_library",
                        "actions", "查看说明书 / 设置用药提醒 / 加入药箱"),
                null));
        nodes.add(node("drug_answer", "llm", "药品说明回答生成", "DeepSeek 流式输出", 7, 1.0,
                "结合药品结构化字段与用户最初问题流式生成回答，严格依据提供的适应症、用法用量、禁忌等字段说明，资料未覆盖的部分如实说明，涉及剂量与禁忌时提示遵医嘱。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议"),
                MYSQL_DRUG_ANSWER_PROMPT));

        // 健康知识分支
        nodes.add(node("health_handler", "agent", "健康知识问答", "HealthQaHandler 状态机", 3, 3.0,
                "按主题选择、持续时间澄清、知识解答、追问引导的状态机推进健康对话。开启 RAG 时结合知识库检索片段作答，未开启或无命中时基于通用健康知识生成通俗解答并给出就医提示。",
                Map.of("topics", workflowProperties.getGuideTopics(),
                        "durationOptions", workflowProperties.getHealthDurationOptions(),
                        "followupOptions", workflowProperties.getHealthFollowupOptions(),
                        "invite", workflowProperties.getHealthInviteText(),
                        "ragSwitch", "mediwise.agent.rag.enabled = " + agentProperties.getRag().isEnabled()),
                promptText(promptProperties.getChatSystem(), "（健康知识回答默认提示词）")));
        nodes.add(node("health_topic", "confirm", "主题引导", "quick_reply", 4, 3.0,
                "首次进入健康知识板块时展示常见健康主题选项供用户点选，也可直接输入想咨询的健康问题。",
                Map.of("question", workflowProperties.getHealthTopicQuestion()), null));
        nodes.add(node("health_clarify", "confirm", "持续时间澄清", "多轮信息收集", 5, 3.0,
                "围绕已选健康主题询问症状持续时间，提供常见时长快捷选项，收集后连同主题一起组成检索问题。",
                Map.of("question", workflowProperties.getHealthDurationQuestion(),
                        "options", workflowProperties.getHealthDurationOptions()), null));
        nodes.add(node("health_rag", "retrieval", "健康知识向量检索", agentProperties.getRag().getCollectionName(), 6, 3.0,
                "将健康主题与症状时长（或追问内容）向量化，按 TopK 与余弦相似度阈值检索相关的健康指南、症状问答或说明书分块，并整理为带标题与来源的参考上下文。",
                Map.of("enabled", agentProperties.getRag().isEnabled(),
                        "collection", agentProperties.getRag().getCollectionName(),
                        "topK", agentProperties.getRag().getTopK(),
                        "similarityThreshold", agentProperties.getRag().getSimilarityThreshold(),
                        "embeddingModel", agentProperties.getEmbedding().getModel(),
                        "kbScope", "健康指南 / 症状问答 / 用药指南 / PDF 说明书",
                        "emptyFallback", "默认健康提示词"),
                null));
        nodes.add(node("health_answer", "llm", "健康知识流式解答", "DeepSeek 流式输出", 7, 3.0,
                "结合健康主题、持续时间与检索参考片段流式生成健康解答，先说明常见原因和日常护理，出现警示症状时建议及时就医，结尾给出实用建议。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议"),
                promptText(promptProperties.getRagAnswer(), "（RAG 片段回答约束提示词）")));
        nodes.add(node("health_followup", "confirm", "追问选项", "quick_reply · 多轮引导", 8, 3.0,
                "回答结束后展示「再详细讲讲 / 换个健康问题 / 帮我设置用药提醒 / 结束咨询」选项。继续追问时携带健康主题再次检索并解答；选择换主题则重新进入主题引导；选择结束则固定回复收尾。",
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
                "模型根据对话上下文调用工具：查询药箱列表、从药品库添加药品到药箱、生成时间选择卡片、生成待确认计划。",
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

        // 闲聊分支
        nodes.add(node("chitchat", "llm", "闲聊 / 通用问答", "ChitchatHandler", 3, 7.2,
                "负责问候、日常闲聊与通用问题问答，以自然友好的语气直接回答；通用问题在开启知识库增强时可参考非结构化知识文档组织回答。",
                Map.of("model", aiProperties.getDeepseekModel(),
                        "stream", "SSE DeepSeek 协议"),
                promptText(promptProperties.getWorkflowChitchat(),
                        "（闲聊提示词）")));
        nodes.add(node("end", "end", "SSE 输出与持久化", "双表 + 埋点", 9, 3.4,
                "统一 DeepSeek 协议 SSE 输出；正文写入 conversation_messages，卡片/选项写入 message_interactions，全链路写入 ai_workflow_traces。",
                Map.of("messages", "conversation_messages", "interactions", "message_interactions", "traces", "ai_workflow_traces"),
                null));
        result.put("nodes", nodes);

        List<Map<String, Object>> edges = new ArrayList<>();
        edges.add(edge("start", "router", "用户输入"));
        edges.add(edge("router", "drug_handler", "药品咨询"));
        edges.add(edge("router", "health_handler", "健康知识"));
        edges.add(edge("router", "reminder_handler", "用药提醒"));
        edges.add(edge("router", "chitchat", "通用对话"));

        // 药品咨询分支
        edges.add(edge("drug_handler", "drug_mysql", "药名关键词"));
        edges.add(edge("drug_mysql", "drug_confirm", "候选药品列表"));
        edges.add(edge("drug_confirm", "drug_card", "确认目标药品"));
        edges.add(edge("drug_card", "drug_answer", "药品字段上下文"));
        edges.add(edge("drug_answer", "end", "流式回答"));

        // 健康知识分支
        edges.add(edge("health_handler", "health_topic", "首次进入"));
        edges.add(edge("health_topic", "health_clarify", "选定主题"));
        edges.add(edge("health_clarify", "health_rag", "主题 + 持续时间"));
        edges.add(edge("health_rag", "health_answer", "检索片段上下文"));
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

    /** 药品咨询最终回答的内置提示词模板：仅基于 MySQL 药品字段作答，禁止编造剂量与禁忌 */
    private static final String MYSQL_DRUG_ANSWER_PROMPT = """
            用户已确认要咨询的药品是「{confirmed}」，其最初的问题是：「{originalQuery}」。
            以下是平台药品库中该药品的最新结构化说明资料：
            {detailText}（【商品名称】【通用名称】【适应症】【用法用量】【单次用量】【每日次数】【餐时】【注意事项】【禁忌】等）
            回答要求：
            1. 严格基于上述药品字段回答用户问题，不得编造资料中未出现的剂量、适应症、禁忌或相互作用；资料未覆盖的信息请如实说明，并建议咨询医生或药师。
            2. 涉及用药剂量、禁忌、特殊人群或联合用药时，明确提示遵医嘱或严格按说明书使用。
            3. 药品资料卡片已在上方展示，正文无需大段重复卡片摘要，重点解答用户最初的问题。
            """;

    /**
     * 组装画布节点展示对象。
     *
     * @param id          节点唯一标识
     * @param type        节点类型（start / router / agent / db / confirm / card / llm / retrieval / tool / action / end 等）
     * @param title       节点标题
     * @param subtitle    副标题（实现类或模型说明）
     * @param col         画布列坐标
     * @param row         画布行坐标
     * @param description 节点职责说明
     * @param config      节点运行参数快照
     * @param prompt      节点提示词文本（可为 null，表示无独立提示词）
     * @return 保持插入顺序的节点键值对
     */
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

    /**
     * 组装画布有向连线对象。
     *
     * @param source 起点节点 ID
     * @param target 终点节点 ID
     * @param label  连线条件或传递内容说明
     * @return 含 source、target、label 的连线键值对
     */
    private Map<String, Object> edge(String source, String target, String label) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("source", source);
        e.put("target", target);
        e.put("label", label);
        return e;
    }

    /**
     * 取生效提示词文本：Nacos 已配置非空白内容时展示配置值，否则展示默认提示词说明占位。
     *
     * @param configured   Nacos 配置的提示词（可为 null）
     * @param fallbackHint 未配置时的默认提示词说明文案
     * @return 用于画布展示的提示词字符串
     */
    private String promptText(String configured, String fallbackHint) {
        return configured != null && !configured.isBlank() ? configured : fallbackHint;
    }
}
