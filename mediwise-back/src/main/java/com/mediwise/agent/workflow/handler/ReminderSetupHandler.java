package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.ReminderAiService;
import com.mediwise.agent.workflow.ReminderTools;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.agent.workflow.WorkflowTraceService;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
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

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 用药提醒板块：工具 Agent 收集参数生成提议卡 + 宿主状态机负责确认执行的多轮状态机。
 * <p>职责边界清晰（Host-controlled write execution）：模型只负责理解自然语言、查药箱、提议方案/删除卡，
 * 真正的创建/修改与删除只在 {@code resolveConfirm} 中按用户确认的卡上原参数执行，不再把写库权限交给模型。
 * 会话内通过 {@code reminder} 状态区分 {@code collect}（收参草稿）、{@code time_pick}（时间选择中）、
 * {@code create}（创建待确认）与 {@code delete}（删除待确认）四个阶段。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
@Slf4j
@Component
public class ReminderSetupHandler implements WorkflowHandler {

    /** 用药提醒在状态存储中的场景标识 */
    public static final String SCENE = "reminder";

    /** 确认创建完成或删除完成后实时下发给 App 的 SSE 事件名（App 收到后立即对账本地系统闹钟） */
    public static final String EVENT_REMINDER_CHANGED = "reminder_changed";

    /** 协议标记头：创建计划确认卡 */
    private static final String MARK_PLAN = "[[REMINDER_PLAN_CONFIRM]]";
    /** 协议标记头：删除提醒确认卡 */
    private static final String MARK_DELETE = "[[REMINDER_DELETE_CONFIRM]]";
    /** 协议标记头：提醒时间选择卡片 */
    private static final String MARK_TIME = "[[REMINDER_TIME_PICK]]";

    /** 工作流状态存储，保存提醒草稿、时间选择与待确认状态 */
    private final WorkflowStateStore stateStore;
    /** 板块公共固定回复、快捷选项、落库与限流能力 */
    private final WorkflowHandlerSupport support;
    /** 提醒确认/取消按钮文案及状态有效期配置 */
    private final WorkflowProperties workflowProperties;
    /** 工作流追踪服务，记录计划提议、确认及删除执行结果 */
    private final WorkflowTraceService traceService;
    /** 运行时提示词配置，优先提供提醒 Agent 系统指令 */
    private final AgentPromptProperties promptProperties;
    /** 用户药箱 Mapper，供提醒工具查询药箱药品 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒 Mapper，供提醒工具查询提醒和校验归属 */
    private final ReminderMapper reminderMapper;
    /** 提醒领域服务，仅由宿主确认状态机调用执行创建/删除 */
    private final ReminderService reminderService;
    /** 会话消息服务，提供最近历史消息供提醒 Agent 恢复上下文 */
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    /** 用户药箱服务，供工具从药品库确认后加药 */
    private final UserMedicineService userMedicineService;
    /** 药品名索引服务，用于卡片入口按 libraryId 精确查药及候选药名核对 */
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
                                WorkflowProperties workflowProperties,
                                WorkflowTraceService traceService,
                                AgentPromptProperties promptProperties,
                                UserMedicineMapper userMedicineMapper,
                                ReminderMapper reminderMapper,
                                ReminderService reminderService,
                                com.mediwise.agent.workflow.ConversationMessageService conversationMessageService,
                                UserMedicineService userMedicineService,
                                com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService,
                                @Qualifier("workflowAgentChatModel") OpenAiChatModel agentChatModel) {
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
        this.promptProperties = promptProperties;
        this.userMedicineMapper = userMedicineMapper;
        this.reminderMapper = reminderMapper;
        this.reminderService = reminderService;
        this.conversationMessageService = conversationMessageService;
        this.userMedicineService = userMedicineService;
        this.medicineNameIndexService = medicineNameIndexService;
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
     * <p>实现：优先按 {@code reminder} 场景状态处理（时间选择中 / 确认待执行 / 草稿收集续问）；无状态时才运行工具 Agent 收参。
     * 所有分支均返回 {@code handled=true}，创建与删除成功的回复在 close 前发送 {@code reminder_changed} 事件供 App 即时挂/撤本地闹钟。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        com.mediwise.agent.workflow.state.WorkflowState.ReminderState state = readState(context.sessionId());
        if (state != null) {
            String kind = state.kind == null ? "create" : state.kind;
            switch (kind) {
                case "time_pick" -> {
                    return handleTimePickTurn(context, state);
                }
                case "collect" -> {
                    if (isCancelText(context.message())) {
                        safeDeleteState(context.sessionId());
                        return fixedHandled(context, "好的，已取消本次提醒设置，需要时再叫我～", null);
                    }
                    JSONObject draft = state.request != null ? state.request.getJSONObject("draftRequest") : null;
                    String note = buildDraftNote(draft, state.summary);
                    String reply = runAgent(context, note);
                    Long libId = context.request().getLibraryId() != null ? context.request().getLibraryId()
                            : (state.request != null ? state.request.getLong("libraryId") : null);
                    return routeAgentReply(context, reply, draft, libId);
                }
                case "delete" -> {
                    ChatWorkflowDispatcher.RouteResult deleteResolved = resolveDeleteConfirm(context, state);
                    if (deleteResolved != null) {
                        return deleteResolved;
                    }
                    String reply = runAgent(context, "用户此前在确认删除提醒（" + state.summary + "），但未直接确认而是提出新内容。请忽略原删除请求，按用户本轮最新诉求处理。");
                    return routeAgentReply(context, reply, null, context.request().getLibraryId());
                }
                default -> {
                    // kind 为 create 或兼容旧数据空 kind
                    ChatWorkflowDispatcher.RouteResult createResolved = resolveCreateConfirm(context, state);
                    if (createResolved != null) {
                        return createResolved;
                    }
                    JSONObject draft = state.request;
                    String text = context.message();
                    saveCollectState(context, draft, "用户针对待确认提醒提出了修改/补充：" + text);
                    String note = buildDraftNote(draft, null) + "\n用户本轮补充/修改意见：" + text
                            + "。请只修改用户指出的字段，其余保持草稿参数不变，重新调用 proposeReminderPlan 生成确认卡（不要重复问用户已提供的字段）。";
                    String reply = runAgent(context, note);
                    return routeAgentReply(context, reply, draft, context.request().getLibraryId());
                }
            }
        }

        String handoffNote = StringUtils.hasText(context.contextSummary())
                ? context.contextSummary() : null;
        // 无精确 libraryId 但路由带来上下文药名提示时（如药品咨询后点「设置用药提醒」），一并交给提醒 Agent 参考核对
        if (context.request().getLibraryId() == null && StringUtils.hasText(context.drugNameHint())) {
            String hintNote = "本轮对话上下文提示关联药品「" + context.drugNameHint()
                    + "」。请先调用 listMedicines 核对用户药箱中是否有该药（有则优先匹配对应条目 id），"
                    + "并向用户确认是否就是为「" + context.drugNameHint() + "」设置提醒，不要未经确认直接编造其它药品。";
            handoffNote = StringUtils.hasText(handoffNote) ? handoffNote + "\n" + hintNote : hintNote;
        }
        String reply = runAgent(context, handoffNote);
        return routeAgentReply(context, reply, null, context.request().getLibraryId());
    }

    /**
     * 处理时间选择卡片阶段的一轮输入：点预设（回传逗号时间值）或输入合法 HH:mm 列表时直接续参生成确认计划；
     * 点「自定义时间」时固定引导用户输入格式并保留 time_pick 状态。
     *
     * @param context 请求上下文
     * @param state   kind=time_pick 的状态（request 含 frequency/medicineName/values/libraryId）
     * @return 本轮路由结果
     */
    private ChatWorkflowDispatcher.RouteResult handleTimePickTurn(HandlerContext context,
                                                                 com.mediwise.agent.workflow.state.WorkflowState.ReminderState state) {
        String text = context.message();
        JSONObject req = state.request != null ? state.request : JSONUtil.createObj();
        String medicineName = req.getStr("medicineName", state.summary == null ? "" : state.summary);
        Integer frequency = req.getInt("frequency", 3);
        Long libraryId = req.getLong("libraryId");

        if ("自定义时间".equals(text)) {
            saveTimePickState(context.sessionId(), medicineName, frequency, readValues(req), libraryId);
            return fixedHandled(context, "好的，请直接输入具体的服药时间，格式如「07:15」；如果每天多次，用逗号分隔，例如「08:00,20:00」。", null);
        }

        List<String> chosenTimes = parseTimeInput(text, readValues(req));
        if (!chosenTimes.isEmpty()) {
            String timeListJson = JSONUtil.toJsonStr(chosenTimes);
            String note = "【时间已选定，禁止再让用户选时间】用户正在为药品「" + medicineName + "」设置每日 " + chosenTimes.size()
                    + " 次的提醒（原卡片频次参考 " + frequency + "），刚刚选定了提醒时刻 " + String.join("、", chosenTimes)
                    + "。请把这些精确时间作为 times=" + timeListJson + "，frequency=" + chosenTimes.size()
                    + " 传入 proposeReminderPlan 生成确认计划；不要再调用 suggestReminderTimes。药箱条目 id 先调用 listMedicines 按药名匹配；"
                    + "如需剂量未提供，doseText 可先传空串或已知值。";
            String reply = runAgent(context, note);
            // 若 Agent 仍返回非计划文本（如还需确认药名），回到 collect 状态并保留已选时间供下轮复用
            return routeAgentReplyWithTimeFallback(context, reply, chosenTimes, medicineName, libraryId);
        }

        String note = "【正在进行提醒时间选择】当前在为药品「" + medicineName + "」选择每日 " + frequency + " 次提醒的时刻。"
                + "用户刚才的输入不是明确时间点，请简短回应其疑问并引导其点击时间卡片选项或直接输入 HH:mm 时间。";
        String reply = runAgent(context, note);
        if (containsAny(reply, MARK_TIME, MARK_PLAN, MARK_DELETE)) {
            return routeAgentReply(context, reply, null, libraryId);
        }
        saveTimePickState(context.sessionId(), medicineName, frequency, readValues(req), libraryId);
        return fixedHandled(context, reply, null);
    }

    /**
     * 确认待创建计划的宿主处理：只按卡片保存的原始 request 参数落库，绝不让模型重新拼参数。
     *
     * @param context 请求上下文
     * @param pending 待创建计划状态
     * @return 已处理结果；返回 null 表示用户输入需要按草稿修改续问
     */
    private ChatWorkflowDispatcher.RouteResult resolveCreateConfirm(HandlerContext context,
                                                                    com.mediwise.agent.workflow.state.WorkflowState.ReminderState pending) {
        String text = context.message();
        String confirm = workflowProperties.getReminderConfirmOption();
        String cancel = workflowProperties.getReminderCancelOption();
        String reedit = workflowProperties.getReminderReeditOption();

        if (text.equals(confirm) || isNaturalConfirm(text)) {
            return executeCreatePlan(context, pending);
        }
        if (text.equals(cancel) || isCancelText(text)) {
            safeDeleteState(context.sessionId());
            return fixedHandled(context, "好的，已取消这次提醒设置。", null);
        }
        if (text.equals(reedit)) {
            // 保留结构化草稿参数，引导用户只说要改哪一项（0 LLM 调用）
            JSONObject req = JSONUtil.createObj()
                    .set("draftRequest", pending.request)
                    .set("draftSummary", pending.summary);
            putLibraryIdIfPresent(req, context.request().getLibraryId());
            saveCollectStateRaw(context.sessionId(), req, "原待确认草稿：" + pending.summary);
            return fixedHandled(context,
                    "好的，原方案是：\n" + (pending.summary == null ? "" : pending.summary)
                            + "\n请告诉我要改哪一项（例如「改成早8点、晚8点」「每次2片」或「改成工作日吃」），我会按你的修改重新出确认卡。",
                    null);
        }
        // 其它自由文本视为针对当前草稿的修改意见，草稿 JSON 保留在状态中
        return null;
    }

    /**
     * 执行创建计划落库并下发确认完成提示与闹钟同步事件。
     *
     * @param context 请求上下文
     * @param pending 待创建状态
     * @return 固定回复结果
     */
    private ChatWorkflowDispatcher.RouteResult executeCreatePlan(HandlerContext context,
                                                                com.mediwise.agent.workflow.state.WorkflowState.ReminderState pending) {
        if (pending.request == null) {
            safeDeleteState(context.sessionId());
            return fixedHandled(context, "原提醒方案信息已失效，请重新告诉我药品名称和服药时间，我重新为你整理。", null);
        }
        try {
            CreateReminderPlanRequest plan = JSONUtil.toBean(pending.request, CreateReminderPlanRequest.class);
            List<com.mediwise.dto.response.ReminderResponse> reminders = reminderService.createPlan(context.userId(), plan);
            safeDeleteState(context.sessionId());
            traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                    "REMINDER_CONFIRMED", "SUCCESS", "count=" + reminders.size());
            String summary = reminders.stream()
                    .map(r -> r.getMedicineName() + " " + r.getTime()
                            + (r.getDoseText() == null || r.getDoseText().isBlank() ? "" : " " + r.getDoseText()))
                    .collect(Collectors.joining("；"));
            String text = "提醒创建成功：" + summary + "。到点会按手机系统闹钟提醒，也可到 App 的「提醒」页面查看和管理。";
            sendFixedWithReminderEvent(context, text, "created", reminders.size());
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        } catch (Exception e) {
            log.warn("用户确认后创建提醒失败: {}", e.getMessage());
            traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                    "REMINDER_CONFIRMED", "FAIL", e.getMessage());
            // 失败保留待确认状态，重新下发确认/重填/取消按钮便于一键重试或修改
            stateStore.put(SCENE, context.sessionId(), pending.serialize(), support.stateTtlMinutes());
            String reason = friendlyError(e);
            String confirm = workflowProperties.getReminderConfirmOption();
            String reedit = workflowProperties.getReminderReeditOption();
            String cancel = workflowProperties.getReminderCancelOption();
            List<WorkflowHandlerSupport.Option> options = List.of(
                    new WorkflowHandlerSupport.Option(confirm, confirm, "REMINDER_CONFIRM"),
                    new WorkflowHandlerSupport.Option(reedit, reedit, "REMINDER_REEDIT"),
                    new WorkflowHandlerSupport.Option(cancel, cancel, "REMINDER_CANCEL"));
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(),
                    "创建提醒失败：" + reason + "。你可以点「" + confirm + "」重试，或点「" + reedit + "」修改方案。",
                    context.rateKey(), context.rateCountBefore(),
                    () -> support.sendQuickReply(context.emitter(), context.cancelled(), "请选择下一步操作：", options, null),
                    support.quickReplyPayload("请选择下一步操作：", options));
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
    }

    /**
     * 确认待删除提醒的宿主处理：仅按状态中已验证归属的 reminderId 软停用，失败保留状态可重试。
     *
     * @param context 请求上下文
     * @param pending 待删除状态
     * @return 已处理结果或 null（非确认输入交上层处理）
     */
    private ChatWorkflowDispatcher.RouteResult resolveDeleteConfirm(HandlerContext context,
                                                                   com.mediwise.agent.workflow.state.WorkflowState.ReminderState pending) {
        String text = context.message();
        String deleteConfirm = workflowProperties.getReminderDeleteConfirmOption();
        String deleteCancel = workflowProperties.getReminderDeleteCancelOption();
        String cancel = workflowProperties.getReminderCancelOption();

        if (text.equals(deleteCancel) || text.equals(cancel)) {
            safeDeleteState(context.sessionId());
            return fixedHandled(context, "好的，已取消删除提醒。", null);
        }
        if (text.equals(deleteConfirm) || isNaturalConfirm(text)) {
            Long reminderId = pending.reminderId;
            try {
                reminderService.delete(context.userId(), reminderId);
                safeDeleteState(context.sessionId());
                traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                        "REMINDER_CONFIRMED", "DELETE_SUCCESS", "id=" + reminderId);
                sendFixedWithReminderEvent(context, "提醒已删除，历史服药记录仍会保留。需要调整其它提醒随时告诉我。", "deleted", 1);
            } catch (Exception e) {
                traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                        "REMINDER_CONFIRMED", "DELETE_FAIL", e.getMessage());
                stateStore.put(SCENE, context.sessionId(), pending.serialize(), support.stateTtlMinutes());
                String confirm = workflowProperties.getReminderDeleteConfirmOption();
                String dcancel = workflowProperties.getReminderDeleteCancelOption();
                List<WorkflowHandlerSupport.Option> options = List.of(
                        new WorkflowHandlerSupport.Option(confirm, confirm, "REMINDER_DELETE_CONFIRM"),
                        new WorkflowHandlerSupport.Option(dcancel, dcancel, "REMINDER_DELETE_CANCEL"));
                support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                        context.cancelled(), context.reqMsgId(), context.respMsgId(),
                        "删除提醒失败：" + friendlyError(e) + "。你可以重试确认或取消。",
                        context.rateKey(), context.rateCountBefore(),
                        () -> support.sendQuickReply(context.emitter(), context.cancelled(), "是否继续删除？", options, null),
                        support.quickReplyPayload("是否继续删除？", options));
            }
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
        // 非删除确认输入：清理删除待确认态，按用户新诉求继续处理
        safeDeleteState(context.sessionId());
        return null;
    }

    /**
     * 处理创建/修改计划确认协议 JSON：容错解析，异常或无 request 时降级为友好的继续追问而非抛异常中断 SSE。
     *
     * @param context 请求上下文
     * @param planJson 协议标记后的 JSON 文本
     * @param draftToKeep 解析失败时可沿用的旧草稿
     * @param libraryId 入口或上下文关联的药品库 id（可空）
     * @return 路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askConfirm(HandlerContext context, String planJson,
                                                          JSONObject draftToKeep, Long libraryId) {
        JSONObject plan;
        try {
            plan = JSONUtil.parseObj(planJson);
        } catch (Exception e) {
            traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP", "REMINDER_PLAN_PARSE_FAIL", "ERROR", e.getMessage());
            saveCollectState(context, draftToKeep, "计划参数序列化解析失败，需重新生成");
            return fixedHandled(context, "刚才的方案参数整理出了点小问题，麻烦把服药时间和剂量再确认一下，我重新生成提醒方案。", null);
        }
        String error = plan.getStr("error");
        if (StringUtils.hasText(error)) {
            saveCollectState(context, draftToKeep, error);
            return fixedHandled(context, error, null);
        }
        JSONObject request = plan.getJSONObject("request");
        if (request == null) {
            saveCollectState(context, draftToKeep, "计划 request 缺失");
            return fixedHandled(context, "提醒方案里还缺少具体参数，能再补充一下药品、时间和剂量吗？", null);
        }
        putLibraryIdIfPresent(request, libraryId);
        String summary = plan.getStr("summary", "");
        stateStore.put(SCENE, context.sessionId(), new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "create", summary, request, null).serialize(), support.stateTtlMinutes());
        traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                "REMINDER_PROPOSED", "PROPOSED", summary);

        String question = "确认无误后我会立即创建提醒；也可以重新填写或取消。";
        String confirm = workflowProperties.getReminderConfirmOption();
        String reedit = workflowProperties.getReminderReeditOption();
        String cancel = workflowProperties.getReminderCancelOption();
        List<WorkflowHandlerSupport.Option> options = List.of(
                new WorkflowHandlerSupport.Option(confirm, confirm, "REMINDER_CONFIRM"),
                new WorkflowHandlerSupport.Option(reedit, reedit, "REMINDER_REEDIT"),
                new WorkflowHandlerSupport.Option(cancel, cancel, "REMINDER_CANCEL"));
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(),
                "提醒计划已整理好，请确认：\n" + summary,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                        () -> safeDeleteState(context.sessionId())),
                support.quickReplyPayload(question, options));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 发送时间选择卡片并持久化 {@code time_pick} 状态（供下一轮预设点选/自定义时间识别与路由回归）。
     *
     * @param context     请求上下文
     * @param payloadJson 工具返回的时间卡片 JSON 字符串
     * @return 路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askTimePick(HandlerContext context, String payloadJson) {
        JSONObject payload;
        try {
            payload = JSONUtil.parseObj(payloadJson);
        } catch (Exception e) {
            return fixedHandled(context, "请选择提醒时间，也可以直接输入时间（如 08:00,20:00）。", null);
        }
        String medicineName = payload.getStr("medicineName", "");
        Integer frequency = payload.getInt("frequency", 3);
        List<String> optionValues = new ArrayList<>();
        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        var arr = payload.getJSONArray("options");
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (o != null && StringUtils.hasText(o.getStr("value"))) {
                    String label = o.getStr("label", o.getStr("value"));
                    String value = o.getStr("value");
                    options.add(new WorkflowHandlerSupport.Option(label, value));
                    optionValues.add(value);
                }
            }
        }
        Long libraryId = context.request().getLibraryId();
        saveTimePickState(context.sessionId(), medicineName, frequency, optionValues, libraryId);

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
     * 保存待删除提醒 ID 和摘要到状态，并发送确认删除/取消删除选项；真正软停用仅在用户确认后执行。
     *
     * @param context     请求上下文
     * @param payloadJson 含 reminderId 与 summary 的 JSON 字符串
     * @return 路由结果
     */
    private ChatWorkflowDispatcher.RouteResult askDeleteConfirm(HandlerContext context, String payloadJson) {
        JSONObject payload;
        try {
            payload = JSONUtil.parseObj(payloadJson);
        } catch (Exception e) {
            return fixedHandled(context, "请告诉我具体要删除哪一条提醒（药品和时间），我再帮你核对。", null);
        }
        Long reminderId = payload.getLong("reminderId");
        String summary = payload.getStr("summary", "");
        stateStore.put(SCENE, context.sessionId(), new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "delete", summary, null, reminderId).serialize(), support.stateTtlMinutes());
        String question = "确认删除这条提醒吗？删除后不再响铃，历史服药记录仍保留。";
        String confirm = workflowProperties.getReminderDeleteConfirmOption();
        String cancel = workflowProperties.getReminderDeleteCancelOption();
        List<WorkflowHandlerSupport.Option> options = List.of(
                new WorkflowHandlerSupport.Option(confirm, confirm, "REMINDER_DELETE_CONFIRM"),
                new WorkflowHandlerSupport.Option(cancel, cancel, "REMINDER_DELETE_CANCEL"));
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(),
                "找到要删除的提醒：\n" + summary,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                        () -> safeDeleteState(context.sessionId())),
                support.quickReplyPayload(question, options));
        traceService.event(context.userId(), context.sessionId(), "REMINDER_SETUP",
                "REMINDER_PROPOSED", "DELETE_PROPOSED", summary);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 解析 Agent 回复中的协议标记并转换为对应交互卡片；纯文本追问则落入 collect 状态保持提醒会话连续。
     *
     * @param context     请求上下文
     * @param reply       Agent 回复文本
     * @param draftToKeep 当前已有草稿（可空）
     * @param libraryId   关联药品库 id（可空）
     * @return 路由结果
     */
    private ChatWorkflowDispatcher.RouteResult routeAgentReply(HandlerContext context, String reply,
                                                               JSONObject draftToKeep, Long libraryId) {
        String safeReply = StringUtils.hasText(reply) ? reply : "还需要补充一点提醒信息，请继续说明。";

        int timeIdx = safeReply.indexOf(MARK_TIME);
        int delIdx = safeReply.indexOf(MARK_DELETE);
        int planIdx = safeReply.indexOf(MARK_PLAN);

        // 按在文本中最先出现的协议标记解析（工具返回原文通常单独成段）
        List<int[]> candidates = new ArrayList<>();
        if (timeIdx >= 0) candidates.add(new int[]{0, timeIdx});
        if (delIdx >= 0) candidates.add(new int[]{1, delIdx});
        if (planIdx >= 0) candidates.add(new int[]{2, planIdx});
        candidates.sort(java.util.Comparator.comparingInt(a -> a[1]));

        for (int[] pair : candidates) {
            int kind = pair[0];
            String mark = kind == 0 ? MARK_TIME : kind == 1 ? MARK_DELETE : MARK_PLAN;
            String json = extractBalancedJson(safeReply, mark);
            if (json == null) {
                continue;
            }
            if (kind == 0) {
                return askTimePick(context, json);
            }
            if (kind == 1) {
                return askDeleteConfirm(context, json);
            }
            return askConfirm(context, json, draftToKeep, libraryId);
        }

        // 纯文本回复说明还在收参阶段：保存 collect 状态与原草稿，下一轮低置信短回复仍回到提醒板块
        JSONObject stateReq = JSONUtil.createObj();
        if (draftToKeep != null) {
            stateReq.set("draftRequest", draftToKeep);
        }
        putLibraryIdIfPresent(stateReq, libraryId);
        saveCollectStateRaw(context.sessionId(), stateReq, safeReply);
        return fixedHandled(context, safeReply, null);
    }

    /**
     * 时间选择阶段返回非确认计划文本时的兜底：若是追问药名等则落入 collect 状态并保存已选时间参数供下轮复用。
     *
     * @param context      请求上下文
     * @param reply        Agent 回复
     * @param chosenTimes  已选时间列表
     * @param medicineName 药品名
     * @param libraryId    关联药品库 id
     * @return 路由结果
     */
    private ChatWorkflowDispatcher.RouteResult routeAgentReplyWithTimeFallback(HandlerContext context, String reply,
                                                                               List<String> chosenTimes, String medicineName, Long libraryId) {
        if (containsAny(reply, MARK_PLAN, MARK_DELETE, MARK_TIME)) {
            return routeAgentReply(context, reply, null, libraryId);
        }
        JSONObject draft = JSONUtil.createObj()
                .set("medicineName", medicineName)
                .set("times", chosenTimes)
                .set("frequency", chosenTimes.size());
        if (libraryId != null) {
            draft.set("libraryId", libraryId);
        }
        String lastQ = StringUtils.hasText(reply) ? reply : "还需要确认药箱条目或剂量信息";
        JSONObject req = JSONUtil.createObj().set("draftRequest", draft);
        putLibraryIdIfPresent(req, libraryId);
        saveCollectStateRaw(context.sessionId(), req, lastQ);
        return fixedHandled(context, lastQ, null);
    }

    /**
     * 运行提醒工具 Agent：只挂载只读与提议型工具（写库权限完全不在模型工具集中）。
     * <p>模型失败最多重试一次；因工具不再具备直接建删计划副作用，重跑循环不会重复落库或删历史。
     * 历史注入限制为最近 8 条且单条截断 400 字，窗口容量调至 40 条避免工具调用帧把 SystemMessage 挤出去。</p>
     *
     * @param context           请求上下文
     * @param extraInstruction  额外的本轮上下文指令（如草稿 JSON、已选时间参数），可空
     * @return Agent 回复文本（可能含协议标记）或降级文案
     */
    private String runAgent(HandlerContext context, String extraInstruction) {
        AiChatSession session = context.session();
        String message = context.request().getMessage();
        Exception lastError = null;

        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ReminderTools tools = new ReminderTools(
                        session.getUserId(), userMedicineMapper, reminderMapper, reminderService,
                        traceService, session.getId(), userMedicineService, medicineNameIndexService);
                MessageWindowChatMemory memory = MessageWindowChatMemory.builder().maxMessages(40).build();
                String system = StringUtils.hasText(promptProperties.getWorkflowReminderSystem())
                        ? promptProperties.getWorkflowReminderSystem()
                        : DEFAULT_REMINDER_SYSTEM;

                StringBuilder contextBlock = new StringBuilder();
                Long libraryId = context.request().getLibraryId();
                if (libraryId != null) {
                    MedicineLibrary lib = medicineNameIndexService.findLibraryById(libraryId);
                    String drugName = lib != null
                            ? (StringUtils.hasText(lib.getTradeName()) ? lib.getTradeName() : lib.getGenericName()) : "";
                    contextBlock.append("\n【卡片入口上下文】用户本次从药品卡片点击「设置用药提醒」，药品库精确 libraryId=")
                            .append(libraryId)
                            .append(StringUtils.hasText(drugName) ? "，准确药名=" + drugName : "")
                            .append("。若 listMedicines 药箱列表里没有这个药名，可调用 addMedicineFromLibrary(libraryId=")
                            .append(libraryId).append(") 将该库内确认药品加入药箱后使用其返回的药箱条目 id。");
                }
                if (StringUtils.hasText(extraInstruction)) {
                    contextBlock.append("\n【本轮流程状态补充】\n").append(extraInstruction);
                }
                if (contextBlock.length() > 0) {
                    system += "\n" + contextBlock;
                }

                memory.add(SystemMessage.from(system));
                seedMemory(session, memory);
                ReminderAiService ai = AiServices.builder(ReminderAiService.class)
                        .chatModel(agentChatModel)
                        .chatMemoryProvider(memoryId -> memory)
                        .tools(tools)
                        .build();
                String reply = ai.chat(message);
                return StringUtils.hasText(reply) ? reply : "好的，请告诉我药品名称和每天服药的时间。";
            } catch (Exception e) {
                lastError = e;
                log.warn("提醒 Agent 调用失败（第 {} 次）: {}", attempt + 1, e.getMessage());
                traceService.event(context.userId(), session.getId(), "REMINDER_SETUP",
                        "REMINDER_AGENT_RETRY", "attempt=" + (attempt + 1), e.getMessage());
            }
        }
        log.error("提醒设置 Agent 重试后仍失败: {}", lastError == null ? "" : lastError.getMessage(), lastError);
        return "抱歉，提醒设置暂时响应超时。你的待确认方案（如有）仍然保留，可以回复「重试」或稍后告诉我具体时间再试一次。";
    }

    /**
     * 将当前会话最近 8 条历史消息（按时间正序，单条最多 400 字）注入 Agent 记忆，过滤空白和系统消息。
     *
     * @param session 当前会话
     * @param memory  待填充的聊天记忆窗口
     */
    private void seedMemory(AiChatSession session, MessageWindowChatMemory memory) {
        try {
            var arr = conversationMessageService.modelHistory(session.getId(), 8);
            for (int i = 0; i < arr.size(); i++) {
                JSONObject msg = arr.getJSONObject(i);
                String role = msg.getStr("role");
                String content = msg.getStr("content");
                if (!StringUtils.hasText(content)) {
                    continue;
                }
                String text = content.length() > 400 ? content.substring(0, 400) : content;
                if ("user".equals(role)) {
                    memory.add(UserMessage.from(text));
                } else if ("assistant".equals(role)) {
                    memory.add(AiMessage.from(text));
                }
            }
        } catch (Exception e) {
            log.warn("提醒 Agent 历史注入失败（忽略）: {}", e.getMessage());
        }
    }

    /**
     * 从协议标记后提取首个完整平衡 JSON 对象字符串（替代贪婪正则，容错尾部多余括号）。
     *
     * @param text 模型回复全文
     * @param marker 协议标记头
     * @return JSON 字符串；未找到完整闭合对象返回 null
     */
    private String extractBalancedJson(String text, String marker) {
        int mIdx = text.indexOf(marker);
        if (mIdx < 0) {
            return null;
        }
        int start = text.indexOf('{', mIdx + marker.length());
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return text.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    /**
     * 解析时间选择输入：若是预设值直接按逗号拆分规范化；否则从自由文本中抽取形如 H:mm / HH:mm 的时间项。
     *
     * @param text   用户输入
     * @param values 上一轮下发的预设选项值列表
     * @return 合法 HH:mm 时间列表；非时间输入返回空列表
     */
    private List<String> parseTimeInput(String text, List<String> values) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        String t = text.trim();
        String source = null;
        for (String v : values) {
            if (v != null && !v.equals("自定义时间") && (v.equals(t) || t.contains(v))) {
                source = v;
                break;
            }
        }
        String candidate = source != null ? source : t;
        List<String> rawList = new ArrayList<>();
        for (String part : candidate.split("[,，、\\s/]+")) {
            if (part.matches("\\d{1,2}:\\d{2}")) {
                rawList.add(part);
            }
        }
        if (rawList.isEmpty()) {
            return List.of();
        }
        try {
            return com.mediwise.service.impl.ReminderServiceImpl.normalizeTimes(rawList);
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 判断是否为简短的口头确认（针对待确认卡片）：
     * 只接受明确正向词，排除任何含“不/别/取消/改/慢”等否定或修改意图的表达，防止误触发落库。
     *
     * @param text 用户输入文本
     * @return 属于明确简短确认时返回 true
     */
    private boolean isNaturalConfirm(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String t = text.trim();
        if (t.length() > 20 || containsAny(t, "不", "别", "取消", "改", "换", "等", "再想", "但是", "不过")) {
            return false;
        }
        String[] parts = t.split("[，,、\\s]+");
        boolean any = false;
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!PART_CONFIRM_PATTERN.matcher(part).matches()) {
                return false;
            }
            any = true;
        }
        return any;
    }

    /** 单段口头确认短语白名单正则（支持“好的，就按这个来”等多段组合，每段都必须命中）。 */
    private static final java.util.regex.Pattern PART_CONFIRM_PATTERN = java.util.regex.Pattern.compile(
            "^(确认|好的|好|可以|行|嗯|嗯嗯|是|是的|对|没问题|就这样|就按这个|就按这个来|按这个|按这个办|确认创建|确认删除|建吧|创建吧|确认吧|删吧)[吧啊呀呢了！!。.]?$");

    /**
     * 判断是否为明确的取消/放弃表达。
     *
     * @param text 用户输入
     * @return 属于取消表达时返回 true
     */
    private boolean isCancelText(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String t = text.trim();
        return t.length() <= 12 && containsAny(t, "算了", "取消", "不用了", "不设置了", "不设了", "别建了", "放弃");
    }

    /**
     * 发送一段固定回复并返回 handled=true 结果。
     *
     * @param context 请求上下文
     * @param text    回复正文
     * @param options 可选快捷按钮（可空）
     * @return handled=true 的路由结果
     */
    private ChatWorkflowDispatcher.RouteResult fixedHandled(HandlerContext context, String text,
                                                            List<WorkflowHandlerSupport.Option> options) {
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), text,
                context.rateKey(), context.rateCountBefore(),
                options != null && !options.isEmpty()
                        ? () -> support.sendQuickReply(context.emitter(), context.cancelled(), text, options, null) : null,
                options != null && !options.isEmpty() ? support.quickReplyPayload(text, options) : null);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 下发带 {@code reminder_changed} 实时事件的固定回复（在 close 前通过 beforeFinish 回调发出事件）。
     *
     * @param context 请求上下文
     * @param text    回复正文
     * @param action  变更类型（created/deleted）
     * @param count   变更涉及条数
     */
    private void sendFixedWithReminderEvent(HandlerContext context, String text, String action, int count) {
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), text,
                context.rateKey(), context.rateCountBefore(),
                () -> {
                    try {
                        context.emitter().sendEvent(EVENT_REMINDER_CHANGED, JSONUtil.createObj()
                                .set("action", action).set("count", count).set("refresh", true).toString());
                    } catch (Exception e) {
                        log.warn("reminder_changed 事件下发失败: {}", e.getMessage());
                    }
                }, null);
    }

    /**
     * 保存时间选择状态（含预设选项值，供下一轮 0 LLM 匹配）。
     *
     * @param sessionId    会话 id
     * @param medicineName 药品名
     * @param frequency    每日频次
     * @param values       预设选项 value 列表
     * @param libraryId    关联药品库 id（可空）
     */
    private void saveTimePickState(Long sessionId, String medicineName, Integer frequency, List<String> values, Long libraryId) {
        JSONObject req = JSONUtil.createObj().set("frequency", frequency).set("medicineName", medicineName)
                .set("values", values == null ? List.of() : values);
        if (libraryId != null) {
            req.set("libraryId", libraryId);
        }
        stateStore.put(SCENE, sessionId, new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "time_pick", medicineName, req, null).serialize(), support.stateTtlMinutes());
    }

    /**
     * 保存草稿收集态（含草稿 JSON 与最近追问）。
     *
     * @param context     请求上下文
     * @param draft       当前草稿 request（可空）
     * @param lastMessage 最近状态说明或问题
     */
    private void saveCollectState(HandlerContext context, JSONObject draft, String lastMessage) {
        JSONObject req = JSONUtil.createObj();
        if (draft != null) {
            req.set("draftRequest", draft);
        }
        putLibraryIdIfPresent(req, context.request().getLibraryId());
        saveCollectStateRaw(context.sessionId(), req, lastMessage);
    }

    /**
     * 直接写入 collect 状态对象。
     *
     * @param sessionId 会话 id
     * @param req       状态扩展 JSON
     * @param lastMsg   最近问题/状态说明
     */
    private void saveCollectStateRaw(Long sessionId, JSONObject req, String lastMsg) {
        stateStore.put(SCENE, sessionId, new com.mediwise.agent.workflow.state.WorkflowState.ReminderState(
                "collect", lastMsg == null ? "" : lastMsg, req, null).serialize(), support.stateTtlMinutes());
    }

    /**
     * 读取 reminder 场景状态并解析，失败返回 null 不阻断主流程。
     *
     * @param sessionId 会话 id
     * @return ReminderState 或 null
     */
    private com.mediwise.agent.workflow.state.WorkflowState.ReminderState readState(Long sessionId) {
        try {
            String raw = stateStore.get(SCENE, sessionId);
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            return com.mediwise.agent.workflow.state.WorkflowState.ReminderState.from(raw);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 删除 reminder 场景状态（异常忽略）。
     *
     * @param sessionId 会话 id
     */
    private void safeDeleteState(Long sessionId) {
        try {
            stateStore.delete(SCENE, sessionId);
        } catch (Exception ignore) {
            // TTL 兜底过期
        }
    }

    /**
     * 从时间卡片状态 JSON 读取 values 列表。
     *
     * @param req 状态 JSON
     * @return 字符串列表
     */
    private List<String> readValues(JSONObject req) {
        var arr = req.getJSONArray("values");
        return arr == null ? List.of() : arr.toList(String.class);
    }

    /**
     * 若上下文有 libraryId 则写入状态 JSON 供后续轮次延续卡片药名提示。
     *
     * @param req       状态 JSON
     * @param libraryId 药品库 id（可空）
     */
    private void putLibraryIdIfPresent(JSONObject req, Long libraryId) {
        if (req != null && libraryId != null) {
            req.set("libraryId", libraryId);
        }
    }

    /**
     * 构建给 Agent 的草稿参数上下文说明，使模型只修改用户指出的字段而不丢原参数。
     *
     * @param draft       草稿 request JSON（可空）
     * @param lastMessage 最近问题或状态说明
     * @return 上下文说明文本
     */
    private String buildDraftNote(JSONObject draft, String lastMessage) {
        StringBuilder sb = new StringBuilder("【当前提醒草稿上下文】");
        if (draft != null) {
            sb.append("已收集的草稿参数 JSON：").append(draft);
        }
        if (StringUtils.hasText(lastMessage)) {
            sb.append("；上一轮助手提问/状态：").append(lastMessage);
        }
        sb.append("。请结合用户本轮回答继续补齐参数，齐全时直接调用 proposeReminderPlan（或删除场景调 proposeDeleteReminder）生成确认卡。");
        return sb.toString();
    }

    /**
     * 清理面向用户的错误文案（去掉可能的类名前缀与技术栈噪音）。
     *
     * @param e 异常对象
     * @return 简洁错误文本
     */
    private String friendlyError(Exception e) {
        String m = e.getMessage();
        if (!StringUtils.hasText(m)) {
            return "服务暂时繁忙，请稍后重试";
        }
        if (m.contains("could not be parsed") || m.contains("SQL")) {
            return "参数格式不正确或服务繁忙，请调整时间格式后重试";
        }
        return m.length() > 80 ? m.substring(0, 80) : m;
    }

    /**
     * 判断字符串是否包含任一子串。
     *
     * @param text 输入文本
     * @param keys 子串列表
     * @return 命中任一返回 true
     */
    private boolean containsAny(String text, String... keys) {
        if (text == null) {
            return false;
        }
        for (String k : keys) {
            if (text.contains(k)) {
                return true;
            }
        }
        return false;
    }

    /** 默认提醒 Agent 系统提示词：与 Nacos {@code workflow-reminder-system} 保持一致——模型只有提议工具，无直接写库工具。 */
    private static final String DEFAULT_REMINDER_SYSTEM = """
            你是用药助手「依尼」的提醒设置专员，通过对话帮用户创建、查询、修改、删除用药提醒。规则：
            1. 一次只问一个缺失的信息，语气亲切简短，不要长篇大论；
            2. 你没有直接创建或删除提醒的工具！只能通过 proposeReminderPlan 生成待确认创建卡片、proposeDeleteReminder 生成待确认删除卡片；真正的写库由系统在用户点确认后执行；
            3. 设置前先调用 listMedicines 确认药品及药箱 id；若药箱没有该药，可从上下文确定精确药品（有 libraryId 或唯一完整药名）时调用 addMedicineFromLibrary 加入药箱；若返回多个候选药名，必须先让用户确认是哪一盒，切勿擅自加药；
            4. 需要用户确定提醒时刻时，调用 suggestReminderTimes 生成时间选择卡片并把返回内容原样作为最终回复；用户已选定时间后禁止重复调用本工具；
            5. 药品、时间、剂量、重复规则齐全后，调用 proposeReminderPlan 生成待确认计划并把返回内容原样作为最终回复；repeatMode 只能是 everyday（每天）/ weekday（工作日，注意是单数 weekday）/ custom（自定义星期）；
            6. repeatMode=custom 时必须把用户指定的周几数字数组传入 customWeekdays（1=周一…7=周日，如每周一三五传 ["1","3","5"]），且向用户复述确认是哪几天；
            7. 时刻格式必须是 HH:mm；mealTiming 只能是 none/before/after/empty；修改提醒时基于当前草稿参数只改用户要求的部分，重新调用 proposeReminderPlan 出确认卡；
            8. 查询提醒调用 listReminders；删除提醒前调用 listReminders 确认 id，再调用 proposeDeleteReminder 生成删除确认卡片并把返回内容原样回复。
            """;
}
