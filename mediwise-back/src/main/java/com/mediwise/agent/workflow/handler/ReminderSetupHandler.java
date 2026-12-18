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

    public static final String SCENE = "reminder";

    private static final Pattern PLAN_PATTERN =
            Pattern.compile("\\[\\[REMINDER_PLAN_CONFIRM\\]\\]\\s*(\\{[\\s\\S]*\\})");
    private static final Pattern DELETE_PATTERN =
            Pattern.compile("\\[\\[REMINDER_DELETE_CONFIRM\\]\\]\\s*(\\{[\\s\\S]*\\})");
    private static final Pattern TIME_PATTERN =
            Pattern.compile("\\[\\[REMINDER_TIME_PICK\\]\\]\\s*(\\{[\\s\\S]*\\})");

    private final WorkflowStateStore stateStore;
    private final WorkflowHandlerSupport support;
    private final com.mediwise.agent.workflow.WorkflowProperties workflowProperties;
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;
    private final AgentPromptProperties promptProperties;
    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;
    private final ReminderService reminderService;
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    private final com.mediwise.service.UserMedicineService userMedicineService;
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;
    @Qualifier("workflowAgentChatModel")
    private final OpenAiChatModel agentChatModel;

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

    @Override
    public ChatIntent intent() {
        return ChatIntent.REMINDER_SETUP;
    }

    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String pending = stateStore.get(SCENE, context.sessionId());
        if (StringUtils.hasText(pending)) {
            ChatWorkflowDispatcher.RouteResult resolved = resolveConfirm(context, pending);
            if (resolved != null) {
                return resolved;
            }
        }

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

    /** 时间选择卡片：用可点选选项代替让用户打字输入时间。 */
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

    private ChatWorkflowDispatcher.RouteResult resolveConfirm(HandlerContext context, String pendingRaw) {
        String text = context.message();
        com.mediwise.agent.workflow.state.WorkflowState.ReminderState pending =
                com.mediwise.agent.workflow.state.WorkflowState.ReminderState.from(pendingRaw);
        if ("delete".equals(pending.kind)) {
            String deleteConfirm = workflowProperties.getReminderDeleteConfirmOption();
            String deleteCancel = workflowProperties.getReminderDeleteCancelOption();
            if (text.equals(deleteConfirm)) {
                try {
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
