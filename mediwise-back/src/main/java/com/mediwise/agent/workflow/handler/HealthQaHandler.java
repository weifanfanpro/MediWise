package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowStateStore;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 健康知识问答板块：主题引导 → 持续时间澄清 → 结合知识库回答 → 追问选项。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Component
public class HealthQaHandler implements WorkflowHandler {

    public static final String SCENE = "health";

    private final WorkflowStateStore stateStore;
    private final WorkflowHandlerSupport support;
    private final WorkflowProperties workflowProperties;
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;

    public HealthQaHandler(WorkflowStateStore stateStore,
                           WorkflowHandlerSupport support,
                           WorkflowProperties workflowProperties,
                           com.mediwise.agent.workflow.WorkflowTraceService traceService) {
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
    }

    @Override
    public ChatIntent intent() {
        return ChatIntent.HEALTH_QA;
    }

    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String raw = stateStore.get(SCENE, context.sessionId());
        List<WorkflowHandlerSupport.Option> topics = parseTopics();

        // 首次进入：主题引导
        if (!StringUtils.hasText(raw)) {
            trace(context, "ENTER", "TOPIC");
            return askTopic(context, topics);
        }

        com.mediwise.agent.workflow.state.WorkflowState.HealthState state =
                com.mediwise.agent.workflow.state.WorkflowState.HealthState.from(raw);
        String step = state.step;
        trace(context, "STEP", step);
        if ("TOPIC".equals(step)) {
            String matched = matchTopic(context.message(), topics);
            String topic = matched != null ? matched : context.message();
            stateStore.put(SCENE, context.sessionId(),
                    new com.mediwise.agent.workflow.state.WorkflowState.HealthState("CLARIFY", topic, null).serialize(),
                    support.stateTtlMinutes());
            trace(context, "CLARIFY_ASK", topic);
            String question = workflowProperties.getHealthDurationQuestion().replace("{topic}", topic);
            List<WorkflowHandlerSupport.Option> options = parseOptions(workflowProperties.getHealthDurationOptions());
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(),
                    "好的，为了给你更贴合的建议，我还想多问一句～",
                    context.rateKey(), context.rateCountBefore(),
                    () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                            () -> stateStore.delete(SCENE, context.sessionId())),
                    support.quickReplyPayload(question, options));
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        if ("CLARIFY".equals(step)) {
            String topic = state.topic == null ? "" : state.topic;
            String duration = context.message();
            trace(context, "ANSWER", topic + " | " + duration);
            stateStore.delete(SCENE, context.sessionId());
            String sysText = "用户通过引导选择的健康主题是「" + topic + "」，持续时间：「" + duration + "」。"
                    + "请结合知识库作答，先说明常见原因和日常护理，语言通俗易懂；"
                    + "如出现警示症状请明确建议及时就医，结尾给 1-2 条实用建议。";
            return answeredPass(context, sysText);
        }

        if ("FOLLOWUP".equals(step)) {
            if ("结束咨询".equals(context.message())) {
                stateStore.delete(SCENE, context.sessionId());
                support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                        context.cancelled(), context.reqMsgId(), context.respMsgId(),
                        "好的，有需要随时再找我，祝你身体健康～",
                        context.rateKey(), context.rateCountBefore(), null);
                return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
            }
            stateStore.delete(SCENE, context.sessionId());
            if ("换个健康问题".equals(context.message())) {
                return askTopic(context, topics);
            }
            // 再详细讲讲 / 自由追问：直接交给模型
            return ChatWorkflowDispatcher.RouteResult.pass();
        }

        stateStore.delete(SCENE, context.sessionId());
        return ChatWorkflowDispatcher.RouteResult.pass();
    }

    private ChatWorkflowDispatcher.RouteResult askTopic(HandlerContext context,
                                                        List<WorkflowHandlerSupport.Option> topics) {
        stateStore.put(SCENE, context.sessionId(),
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("TOPIC", null, null).serialize(),
                support.stateTtlMinutes());
        String question = workflowProperties.getHealthTopicQuestion();
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(),
                workflowProperties.getHealthInviteText(),
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, topics,
                        () -> stateStore.delete(SCENE, context.sessionId())),
                support.quickReplyPayload(question, topics));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    private ChatWorkflowDispatcher.RouteResult answeredPass(HandlerContext context, String sysText) {
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content", sysText);
        String followupQuestion = workflowProperties.getHealthFollowupQuestion();
        List<WorkflowHandlerSupport.Option> followupOptions = parseOptions(workflowProperties.getHealthFollowupOptions());
        Runnable afterFinish = () -> {
            stateStore.put(SCENE, context.sessionId(),
                    new com.mediwise.agent.workflow.state.WorkflowState.HealthState("FOLLOWUP", null, null).serialize(),
                    support.stateTtlMinutes());
            support.sendQuickReply(context.emitter(), context.cancelled(), followupQuestion, followupOptions,
                    () -> stateStore.delete(SCENE, context.sessionId()));
        };
        return new ChatWorkflowDispatcher.RouteResult(false, null, List.of(sys), afterFinish,
                null, support.quickReplyPayload(followupQuestion, followupOptions));
    }

    private void trace(HandlerContext context, String step, String detail) {
        traceService.event(context.userId(), context.sessionId(), "HEALTH_QA",
                "GUIDE_STEP", step, detail);
    }

    private List<WorkflowHandlerSupport.Option> parseTopics() {
        return parseOptions(workflowProperties.getGuideTopics());
    }

    private List<WorkflowHandlerSupport.Option> parseOptions(String raw) {
        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        for (String pair : raw.split(",")) {
            String[] kv = pair.split("\\|", 2);
            if (kv.length == 2 && StringUtils.hasText(kv[0].trim())) {
                options.add(new WorkflowHandlerSupport.Option(kv[0].trim(), kv[1].trim()));
            }
        }
        return options;
    }

    private String matchTopic(String message, List<WorkflowHandlerSupport.Option> topics) {
        if (message == null) {
            return null;
        }
        String text = message.trim();
        for (WorkflowHandlerSupport.Option o : topics) {
            if (text.equals(o.label()) || text.equals(o.value())) {
                return o.label();
            }
        }
        for (WorkflowHandlerSupport.Option o : topics) {
            if (!text.isEmpty() && o.label().contains(text)) {
                return o.label();
            }
        }
        return null;
    }
}
