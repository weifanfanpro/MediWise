package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.ReminderAiService;
import com.mediwise.agent.workflow.ReminderTools;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import com.mediwise.service.UserMedicineService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 用药提醒板块：LangChain4j 工具 Agent，负责创建 / 查询 / 修改 / 删除，创建前二次确认。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Component
public class ReminderSetupHandler implements WorkflowHandler {

    /** 用药提醒在状态存储中的场景标识 */
    public static final String SCENE = "reminder";

    /** 匹配工具返回的创建计划二次确认协议头及 JSON 对象 */
    private static final Pattern PLAN_PATTERN =
            Pattern.compile("\\[\\[REMINDER_PLAN_CONFIRM\\]\\]\\s*(\\{[\\s\\S]*\\})");
    /** 匹配工具返回的删除提醒二次确认协议头及 JSON 对象 */
    private static final Pattern DELETE_PATTERN =
            Pattern.compile("\\[\\[REMINDER_DELETE_CONFIRM\\]\\]\\s*(\\{[\\s\\S]*\\})");
    /** 匹配工具返回的提醒时间选择卡片协议头及 JSON 对象 */
    private static final Pattern TIME_PATTERN =
            Pattern.compile("\\[\\[REMINDER_TIME_PICK\\]\\]\\s*(\\{[\\s\\S]*\\})");

    /** 工作流状态存储，保存待确认的创建/修改计划或待确认删除的提醒 ID */
    private final WorkflowStateStore stateStore;
    /** 板块公共固定回复、快捷选项、落库与限流能力 */
    private final WorkflowHandlerSupport support;
    /** 提醒确认/取消按钮文案及状态有效期配置 */
    private final com.mediwise.agent.workflow.WorkflowProperties workflowProperties;
    /** 工作流追踪服务，记录计划提议、确认及删除执行结果 */
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;
    /** 运行时提示词配置，优先提供提醒 Agent 系统指令 */
    private final AgentPromptProperties promptProperties;
    /** 用户药箱 Mapper，供提醒工具查询药箱药品 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒 Mapper，供提醒工具查询提醒和校验归属 */
    private final ReminderMapper reminderMapper;
    /** 提醒领域服务，执行确认后的创建计划与删除操作 */
    private final ReminderService reminderService;
    /** 会话消息服务，提供最近历史消息供提醒 Agent 恢复上下文 */
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    /** 用户药箱服务，供工具从药品库自动加药及修改药箱数据 */
    private final com.mediwise.service.UserMedicineService userMedicineService;
    /** 药品名索引服务，用于补充卡片入口对应的药名提示 */
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;
    /** 工作流专用大模型客户端（Bean 名 {@code workflowAgentChatModel}），供提醒工具 Agent 推理 */
    @Qualifier("workflowAgentChatModel")
    private final OpenAiChatModel agentChatModel;

    /**
     * 构造用药提醒处理器并注入状态、输出、配置、追踪、药箱、提醒及模型依赖。
     *
     * @param stateStore                 工作流状态存储
     * @param support                    处理器公共能力
     * @param workflowProperties         工作流配置
     * @param traceService               工作流追踪服务
     * @param promptProperties           Agent 提示词配置
     * @param userMedicineMapper         用户药箱 Mapper
     * @param reminderMapper             提醒 Mapper
     * @param reminderService            提醒领域服务
     * @param conversationMessageService 会话消息服务
     * @param userMedicineService        用户药箱服务
     * @param medicineNameIndexService   药品名索引服务
     * @param agentChatModel             工作流专用聊天模型
     */
    public ReminderSetupHandler(WorkflowStateStore stateStore,
                                WorkflowHandlerSupport support,
                                com.mediwise.agent.workflow.WorkflowProperties workflowProperties,
                                com.mediwise.agent.workflow.WorkflowTraceService traceService,
                                AgentPromptProperties promptProperties,
                                UserMedicineMapper userMedicineMapper,
                                ReminderMapper reminderMapper,
                                ReminderService reminderService,
                                com.mediwise.agent.workflow.ConversationMessageService conversationMessageService,
                                UserMedicineService userMedicineService,
                                com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService,
                                @Qualifier("workflowAgentChatModel") OpenAiChatModel agentChatModel) {
        this.userMedicineService = userMedicineService;
        this.medicineNameIndexService = medicineNameIndexService;
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
        this.promptProperties = promptProperties;
        this.userMedicineMapper = userMedicineMapper;
        this.reminderMapper = reminderMapper;
        this.reminderService = reminderService;
        this.conversationMessageService = conversationMessageService;
        this.agentChatModel = agentChatModel;
    }

    /**
     * {@inheritDoc}
     * <p>实现：固定声明用药提醒意图。</p>
     */
    @Override
    public ChatIntent intent() {
        return ChatIntent.REMINDER_SETUP;
    }

    /**
     * {@inheritDoc}
     * <p>实现：先尝试处理待确认创建或删除状态；未消费当前消息时运行 LangChain4j 工具 Agent，
     * 解析其回复中的时间选择、删除确认、计划确认协议标记并转为快捷回复卡片，其余文本直接固定回复。
     * 所有分支均返回 {@code handled=true}，不由主模型链路再次生成回答。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String pending = stateStore.get(SCENE, context.sessionId());
        if (StringUtils.hasText(pending)) {
            ChatWorkflowDispatcher.RouteResult resolved = resolveConfirm(context, pending);
            if (resolved != null) {
                return resolved;
            }
        }

        // Agent 可能返回协议标记，按时间选择、删除确认、创建确认的优先级解析为前端交互卡片
        String reply = runAgent(context);
        Matcher timeMatcher = TIME_PATTERN.matcher(reply == null ? "" : reply);
        if (timeMatcher.find()) {
            return askTimePick(context, timeMatcher.group(1));
        }
        Matcher deleteMatcher = DELETE_PATTERN.matcher(reply == null ? "" : reply);
        if (deleteMatcher.find()) {
            return askDeleteConfirm(context, deleteMatcher.group(1));
        }
        Matcher matcher = PLAN_PATTERN.matcher(reply == null ? "" : reply);
        if (matcher.find()) {
            return askConfirm(context, matcher.group(1));
        }
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), reply,
                context.rateKey(), context.rateCountBefore(), null);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 处理创建/修改计划确认协议：若携带 error 则直接提示错误；否则将待执行请求写入状态并发送确认、重填、取消选项。
     *
     * @param context  请求上下文
     * @param planJson 协议标记后的 JSON 字符串（含 summary 与 request，或 error）
     * @return 始终返回 {@code handled=true} 的路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askConfirm(HandlerContext context, String planJson) {
        JSONObject plan = JSONUtil.parseObj(planJson);
        String error = plan.getStr("error");
        if (StringUtils.hasText(error)) {
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), error,
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
        stateStore.put(SCENE, context.sessionId(), new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "create", plan.getStr("summary", ""), plan.getJSONObject("request"), null).serialize(),
                support.stateTtlMinutes());
        traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                "REMINDER_PROPOSED", "PROPOSED", plan.getStr("summary", ""));
        String question = "确认无误后我会立即创建提醒；也可以重新填写或取消。";
        String confirm = workflowProperties.getReminderConfirmOption();
        String reedit = workflowProperties.getReminderReeditOption();
        String cancel = workflowProperties.getReminderCancelOption();
        List<WorkflowHandlerSupport.Option> options = List.of(
                new WorkflowHandlerSupport.Option(confirm, confirm),
                new WorkflowHandlerSupport.Option(reedit, reedit),
                new WorkflowHandlerSupport.Option(cancel, cancel));
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(),
                "提醒计划已整理好，请确认：\n" + plan.getStr("summary", ""),
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                        () -> stateStore.delete(SCENE, context.sessionId())),
                support.quickReplyPayload(question, options));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 发送时间选择卡片：用可点选选项代替让用户打字输入时间，不在此处写入确认状态。
     *
     * @param context     请求上下文
     * @param payloadJson 含 medicineName、frequency 和 options 数组的 JSON 字符串
     * @return 始终返回 {@code handled=true} 的路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askTimePick(HandlerContext context, String payloadJson) {
        JSONObject payload = JSONUtil.parseObj(payloadJson);
        String medicineName = payload.getStr("medicineName", "");
        Integer frequency = payload.getInt("frequency", 3);
        List<WorkflowHandlerSupport.Option> options = new java.util.ArrayList<>();
        var arr = payload.getJSONArray("options");
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                JSONObject o = arr.getJSONObject(i);
                options.add(new WorkflowHandlerSupport.Option(o.getStr("label"), o.getStr("value")));
            }
        }
        String question = "选择服药提醒时间";
        String text = StringUtils.hasText(medicineName)
                ? "好的，为「" + medicineName + "」选择每日 " + frequency + " 次的提醒时间："
                : "请选择每日提醒时间：";
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), text,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options, null),
                support.quickReplyPayload(question, options));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 保存待删除提醒 ID 和摘要到状态，并发送确认删除/取消删除选项；真正删除仅在用户确认后执行。
     *
     * @param context     请求上下文
     * @param payloadJson 含 reminderId 与 summary 的 JSON 字符串
     * @return 始终返回 {@code handled=true} 的路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askDeleteConfirm(HandlerContext context, String payloadJson) {
        JSONObject payload = JSONUtil.parseObj(payloadJson);
        Long reminderId = payload.getLong("reminderId");
        String summary = payload.getStr("summary", "");
        stateStore.put(SCENE, context.sessionId(), new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "delete", summary, null, reminderId).serialize(), support.stateTtlMinutes());
        String question = "确认删除这条提醒吗？删除后不可恢复。";
        String confirm = workflowProperties.getReminderDeleteConfirmOption();
        String cancel = workflowProperties.getReminderDeleteCancelOption();
        List<WorkflowHandlerSupport.Option> options = List.of(
                new WorkflowHandlerSupport.Option(confirm, confirm),
                new WorkflowHandlerSupport.Option(cancel, cancel));
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(),
                "找到要删除的提醒：\n" + summary,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                        () -> stateStore.delete(SCENE, context.sessionId())),
                support.quickReplyPayload(question, options));
        traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                "REMINDER_PROPOSED", "DELETE_PROPOSED", summary);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 处理提醒确认轮：对删除确认执行归属校验后的删除，对创建确认调用计划创建服务。
     * <p>创建失败时保留待确认状态以便用户回复确认重试；取消时清除状态。非确认且非取消的输入会清除待确认状态并返回 null，
     * 由 {@link #handle(HandlerContext)} 将本条输入作为新指令交给提醒 Agent。</p>
     *
     * @param context    请求上下文
     * @param pendingRaw 状态存储中的提醒确认 JSON
     * @return 已完整处理时返回 {@code handled=true} 结果；未消费当前消息时返回 null
     */
    private ChatWorkflowDispatcher.RouteResult resolveConfirm(HandlerContext context, String pendingRaw) {
        String text = context.message();
        com.mediwise.agent.workflow.state.WorkflowState.ReminderState pending =
                com.mediwise.agent.workflow.state.WorkflowState.ReminderState.from(pendingRaw);
        if ("delete".equals(pending.kind)) {
            String deleteConfirm = workflowProperties.getReminderDeleteConfirmOption();
            String deleteCancel = workflowProperties.getReminderDeleteCancelOption();
            if (text.equals(deleteConfirm)) {
                try {
                    // 删除服务按 userId 校验提醒归属；失败时保留状态以便用户重试或取消
                    reminderService.delete(context.userId(), pending.reminderId);
                    stateStore.delete(SCENE, context.sessionId());
                    traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                            "REMINDER_CONFIRMED", "DELETE_SUCCESS", "id=" + pending.reminderId);
                    support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                            context.cancelled(), context.reqMsgId(), context.respMsgId(),
                            "提醒已删除。", context.rateKey(), context.rateCountBefore(), null);
                } catch (Exception e) {
                    traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                            "REMINDER_CONFIRMED", "DELETE_FAIL", e.getMessage());
                    support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                            context.cancelled(), context.reqMsgId(), context.respMsgId(),
                            "删除提醒失败：" + e.getMessage(), context.rateKey(), context.rateCountBefore(), null);
                }
                return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
            }
            if (text.equals(deleteCancel)) {
                stateStore.delete(SCENE, context.sessionId());
                support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                        context.cancelled(), context.reqMsgId(), context.respMsgId(),
                        "好的，已取消删除提醒。", context.rateKey(), context.rateCountBefore(), null);
                return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
            }
        }
        String confirm = workflowProperties.getReminderConfirmOption();
        String cancel = workflowProperties.getReminderCancelOption();
        if (text.equals(confirm)) {
            CreateReminderPlanRequest plan = JSONUtil.toBean(pending.request, CreateReminderPlanRequest.class);
            try {
                var reminders = reminderService.createPlan(context.userId(), plan);
                traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                        "REMINDER_CONFIRMED", "SUCCESS", "count=" + reminders.size());
                stateStore.delete(SCENE, context.sessionId());
                String summary = reminders.stream()
                        .map(r -> r.getMedicineName() + " " + r.getTime()
                                + (r.getDoseText() == null || r.getDoseText().isBlank() ? "" : " " + r.getDoseText()))
                        .collect(Collectors.joining("；"));
                support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                        context.cancelled(), context.reqMsgId(), context.respMsgId(),
                        "提醒创建成功：" + summary + "。你可以到 App 的「提醒」页面查看和管理。",
                        context.rateKey(), context.rateCountBefore(), null);
            } catch (Exception e) {
                log.warn("用户确认后创建提醒失败: {}", e.getMessage());
                traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                        "REMINDER_CONFIRMED", "FAIL", e.getMessage());
                support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                        context.cancelled(), context.reqMsgId(), context.respMsgId(),
                        "创建提醒失败：" + e.getMessage() + "。你可以稍后回复「" + confirm + "」重试。",
                        context.rateKey(), context.rateCountBefore(), null);
            }
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
        // 非确认回复结束当前确认态，避免过期确认被后续闲聊误触发
        stateStore.delete(SCENE, context.sessionId());
        if (text.equals(cancel)) {
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(),
                    "好的，已取消这次提醒设置。",
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
        return null;
    }

    /**
     * 运行基于 LangChain4j 的提醒工具 Agent：每次尝试独立创建工具实例与 20 条窗口记忆，注入最近 10 条会话历史，
     * 最多尝试 2 次。失败或模型返回空文本时返回降级文案，不将内部异常直接抛给 SSE 主链路。
     * <p>工具均以当前会话所属用户 ID 构造，药箱与提醒操作限定在当前用户数据范围内。</p>
     *
     * @param context 请求上下文
     * @return Agent 回复文本（可能包含待解析的协议标记）或面向用户的降级提示
     */
    private String runAgent(HandlerContext context) {
        AiChatSession session = context.session();
        String message = context.request().getMessage();
        Exception lastError = null;
        // 工具/模型失败自动重试一次，仍失败则给出可操作的手动降级入口
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ReminderTools tools = new ReminderTools(
                        session.getUserId(), userMedicineMapper, reminderMapper, reminderService,
                        traceService, session.getId(), userMedicineService, medicineNameIndexService);
                MessageWindowChatMemory memory = MessageWindowChatMemory.builder().maxMessages(20).build();
                String system = StringUtils.hasText(promptProperties.getWorkflowReminderSystem())
                        ? promptProperties.getWorkflowReminderSystem()
                        : DEFAULT_REMINDER_SYSTEM;
                if (context.request().getLibraryId() != null) {
                    // 药品卡片入口补充 libraryId 上下文：药箱缺药时指示 Agent 自动入库药箱后继续设置
                    String drugName = "";
                    var libs = medicineNameIndexService.search(message, 1);
                    if (!libs.isEmpty()) {
                        drugName = StringUtils.hasText(libs.get(0).getTradeName())
                                ? libs.get(0).getTradeName() : libs.get(0).getGenericName();
                    }
                    system += "\n【卡片入口上下文】用户从药品卡片点击了「设置用药提醒」，药品库 libraryId="
                            + context.request().getLibraryId()
                            + (StringUtils.hasText(drugName) ? "，药名=" + drugName : "")
                            + "。若药箱 listMedicines 中没有该药，请直接调用 addMedicineFromLibrary(libraryId="
                            + context.request().getLibraryId() + ") 自动加入药箱，不要让用户手动去药箱录入，然后继续设置提醒。";
                }
                memory.add(SystemMessage.from(system));
                seedMemory(session, memory);
                ReminderAiService ai = AiServices.builder(ReminderAiService.class)
                        .chatModel(agentChatModel)
                        .chatMemoryProvider(memoryId -> memory)
                        .tools(tools)
                        .build();
                String reply = ai.chat(message);
                return StringUtils.hasText(reply) ? reply : "好的，还需要我帮你做什么吗？";
            } catch (Exception e) {
                lastError = e;
                log.warn("提醒 Agent 调用失败（第 {} 次）: {}", attempt + 1, e.getMessage());
            }
        }
        log.error("提醒设置 Agent 重试后仍失败: {}", lastError == null ? "" : lastError.getMessage(), lastError);
        return "抱歉，提醒设置暂时出了点小状况。你可以稍后重试，或前往「提醒」页面手动添加；"
                + "如果是刚点药品卡片进入，也可以先在「药箱」里确认药品后重新发起。";
    }

    /**
     * 将当前会话最近 10 条历史消息（按时间正序）注入 Agent 记忆；仅接收 role 为 user 或 assistant 且内容非空的记录。
     * 历史读取或解析失败时仅记录告警，不阻断本轮 Agent 调用。
     *
     * @param session 当前会话
     * @param memory  待填充的聊天记忆窗口
     */
    private void seedMemory(AiChatSession session, MessageWindowChatMemory memory) {
        try {
            var arr = conversationMessageService.modelHistory(session.getId(), 10);
            for (int i = 0; i < arr.size(); i++) {
                JSONObject msg = arr.getJSONObject(i);
                String role = msg.getStr("role");
                String content = msg.getStr("content");
                if (!StringUtils.hasText(content)) {
                    continue;
                }
                if ("user".equals(role)) {
                    memory.add(UserMessage.from(content));
                } else if ("assistant".equals(role)) {
                    memory.add(AiMessage.from(content));
                }
            }
        } catch (Exception e) {
            log.warn("提醒 Agent 历史注入失败（忽略）: {}", e.getMessage());
        }
    }

    /** 默认提醒 Agent 系统提示词：约束一次一问、先查药箱、时间卡片、计划二次确认及创建/删除边界 */
    private static final String DEFAULT_REMINDER_SYSTEM = """
            你是用药助手「依尼」的提醒设置专员，通过对话帮用户创建、查询、修改、删除用药提醒。规则：
            1. 一次只问一个缺失的信息，语气亲切简短，不要长篇大论；
            2. 设置前先调用 listMedicines 确认药品及对应 id；若药箱没有该药，且能从上下文确定是药品库药品，直接调用 addMedicineFromLibrary 自动加入药箱，不要让用户手动录入；药名模糊时再让用户确认；
            3. 需要用户确定提醒时刻时，必须调用 suggestReminderTimes 生成时间选择卡片并把返回内容原样作为最终回复，禁止用纯文字让用户输入时间；
            4. 药品、时间、剂量、重复规则齐全后，必须调用 proposeReminderPlan 生成待确认计划，并把工具返回内容原样作为最终回复；
            4. 只有用户明确确认后才调用 createReminderPlan；创建结果口语化告诉用户（药品、时间、剂量、重复规则）；
            5. 时刻格式必须是 HH:mm；repeatMode 只能 everyday/weekdays/custom；mealTiming 只能 none/before/after/empty；
            6. 创建成功后提醒用户可在 App 的「提醒」页面查看和管理；
            7. 查询提醒调用 listReminders；修改提醒按新计划调用 proposeReminderPlan（会覆盖该药旧计划）；
            8. 删除提醒前必须调用 listReminders 确认 id，并向用户复述要删除的药品与时间，用户明确确认后再调用 deleteReminder。
            """;
}
