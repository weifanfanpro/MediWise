package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.agent.workflow.state.WorkflowState.HealthState;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.data.segment.TextSegment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 健康知识问答板块：主题引导 → 持续时间澄清 → 结合非结构化知识库（RAG 可选）回答 → 追问选项。
 * <p>当 {@code mediwise.agent.rag.enabled=true} 时主动检索 Qdrant 中的健康指南/科普片段增强回答；
 * 未开启 RAG、无命中或检索异常时平滑回退默认健康问答提示词。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Component
public class HealthQaHandler implements WorkflowHandler {

    /** 健康问答在状态存储中的场景标识 */
    public static final String SCENE = "health";

    /** 工作流状态存储，保存会话级健康引导步骤 */
    private final WorkflowStateStore stateStore;
    /** 板块公共输出、持久化和限流能力 */
    private final WorkflowHandlerSupport support;
    /** 引导文案、选项配置及状态有效期配置 */
    private final WorkflowProperties workflowProperties;
    /** 工作流链路追踪服务，记录步骤推进和 RAG 命中情况 */
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;
    /** RAG 检索服务，用于从非结构化健康知识库召回参考片段 */
    private final AgentRagChatService ragChatService;

    /**
     * 构造健康问答处理器并注入状态、输出、配置、追踪和检索依赖。
     *
     * @param stateStore        工作流状态存储
     * @param support           处理器公共能力
     * @param workflowProperties 工作流配置
     * @param traceService      工作流追踪服务
     * @param ragChatService    RAG 检索服务
     */
    public HealthQaHandler(WorkflowStateStore stateStore,
                           WorkflowHandlerSupport support,
                           WorkflowProperties workflowProperties,
                           com.mediwise.agent.workflow.WorkflowTraceService traceService,
                           AgentRagChatService ragChatService) {
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
        this.ragChatService = ragChatService;
    }

    /**
     * {@inheritDoc}
     * <p>实现：固定声明健康知识问答意图。</p>
     */
    @Override
    public ChatIntent intent() {
        return ChatIntent.HEALTH_QA;
    }

    /**
     * {@inheritDoc}
     * <p>实现：按 {@code TOPIC}（选主题）、{@code CLARIFY}（问持续时间）、{@code FOLLOWUP}（追问或结束）状态机推进；
     * 引导确认阶段通过 {@link WorkflowHandlerSupport#sendFixedReply} 直接下发 SSE、落库并限流；
     * 生成健康建议阶段先自行检索 RAG 并拼装 system 指令，返回 {@code handled=false} 和 {@code skipVectorRag=true}，
     * 由主模型链路输出回答，并在 {@code afterFinish} 中写入下一轮 FOLLOWUP 状态和追问选项。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String raw = stateStore.get(SCENE, context.sessionId());
        List<WorkflowHandlerSupport.Option> topics = parseTopics();

        // 首次进入：主题引导
        if (!StringUtils.hasText(raw)) {
            trace(context, "ENTER", "TOPIC");
            return askTopic(context, topics);
        }

        HealthState state = HealthState.from(raw);
        String step = state.step;
        trace(context, "STEP", step);
        if ("TOPIC".equals(step)) {
            String matched = matchTopic(context.message(), topics);
            String topic = matched != null ? matched : context.message();
            stateStore.put(SCENE, context.sessionId(),
                    new HealthState("CLARIFY", topic, null).serialize(),
                    support.stateTtlMinutes());
            // 保存主题后进入持续时间澄清；状态在 TTL 内有效，快捷回复发送失败则清理状态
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
            // 澄清完成先清除当前步状态，待主模型回答完成后由 afterFinish 写入 FOLLOWUP
            stateStore.delete(SCENE, context.sessionId());
            String query = (topic + " " + duration).trim();
            String ragContext = retrieveRagContext(context, query);
            String sysText = "用户通过引导选择的健康主题是「" + topic + "」，持续时间：「" + duration + "」。";
            if (StringUtils.hasText(ragContext)) {
                sysText += "请优先结合下方知识库检索到的健康指南/科普片段作答，先说明常见原因和日常护理，语言通俗易懂；"
                        + "检索片段未覆盖的部分可谨慎补充，但不要编造具体药品剂量或禁忌；"
                        + "如出现警示症状请明确建议及时就医，结尾给 1-2 条实用建议。\n\n" + ragContext;
            } else {
                sysText += "请结合常规健康知识作答，先说明常见原因和日常护理，语言通俗易懂；"
                        + "如出现警示症状请明确建议及时就医，结尾给 1-2 条实用建议。";
            }
            return answeredPass(context, sysText, topic, duration);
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
            if ("换个健康问题".equals(context.message())) {
                stateStore.delete(SCENE, context.sessionId());
                return askTopic(context, topics);
            }
            // 再详细讲讲 / 自由追问：同样检索非结构化知识库增强，检索不到则用默认提示词交给模型
            stateStore.delete(SCENE, context.sessionId());
            String topic = state.topic == null ? "" : state.topic;
            String duration = state.duration == null ? "" : state.duration;
            String query = "再详细讲讲".equals(context.message())
                    ? (topic + " 健康护理 注意事项").trim()
                    : (topic + " " + context.message()).trim();
            String ragContext = retrieveRagContext(context, query);
            String nextTopic = StringUtils.hasText(topic) ? topic : context.message();
            String sysText = "用户正在围绕健康主题「" + nextTopic + "」继续追问：「" + context.message() + "」。\n";
            if (StringUtils.hasText(ragContext)) {
                sysText += "请优先参考下方检索到的健康资料，结合上下文简洁、清晰地补充解答，不要重复上一轮的套话，"
                        + "不要编造未在资料中出现的剂量或禁忌；必要时提醒就医。\n\n" + ragContext;
            } else {
                sysText += "请结合上下文与常规健康知识简洁、清晰地补充解答，必要时提醒及时就医。";
            }
            return answeredPass(context, sysText, nextTopic, duration);
        }

        stateStore.delete(SCENE, context.sessionId());
        return ChatWorkflowDispatcher.RouteResult.pass();
    }

    /**
     * 检索非结构化健康知识片段并格式化为上下文文本；RAG 未开启、无命中或检索异常时返回空字符串并降级到默认提示词。
     *
     * @param context 请求上下文，用于记录检索追踪事件
     * @param query   检索查询词（主题、持续时间或追问内容的组合）
     * @return 格式化后的参考资料文本，或空串
     */
    private String retrieveRagContext(HandlerContext context, String query) {
        try {
            List<EmbeddingMatch<TextSegment>> hits = ragChatService.retrieve(query);
            traceService.event(context.userId(), context.sessionId(), "HEALTH_QA",
                    "RAG_RETRIEVE", String.valueOf(hits == null ? 0 : hits.size()), query);
            return hits == null || hits.isEmpty() ? "" : ragChatService.formatHitsContext(hits);
        } catch (Exception e) {
            log.warn("健康问答 RAG 检索失败，回退默认提示词: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 写入 TOPIC 初始状态并直接发送主题引导回复及快捷选项。
     *
     * @param context 请求上下文
     * @param topics  可选健康主题列表
     * @return {@code handled=true} 的路由结果，表示本轮已由板块完整回复
     */
    private ChatWorkflowDispatcher.RouteResult askTopic(HandlerContext context,
                                                        List<WorkflowHandlerSupport.Option> topics) {
        stateStore.put(SCENE, context.sessionId(),
                new HealthState("TOPIC", null, null).serialize(),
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

    /**
     * 构造带健康指导 system 指令的主链路放行结果，并在模型流式回答结束后写入 FOLLOWUP 状态与追问卡片。
     *
     * @param context  请求上下文
     * @param sysText  已融合 RAG 资料或默认规则的 system 提示词
     * @param topic    当前健康主题
     * @param duration 用户补充的持续时间
     * @return {@code handled=false}、{@code skipVectorRag=true} 且携带 afterFinish 回调的路由结果
     */
    private ChatWorkflowDispatcher.RouteResult answeredPass(HandlerContext context, String sysText,
                                                            String topic, String duration) {
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content", sysText);
        String followupQuestion = workflowProperties.getHealthFollowupQuestion();
        List<WorkflowHandlerSupport.Option> followupOptions = parseOptions(workflowProperties.getHealthFollowupOptions());
        Runnable afterFinish = () -> {
            stateStore.put(SCENE, context.sessionId(),
                    new HealthState("FOLLOWUP", topic, duration).serialize(),
                    support.stateTtlMinutes());
            support.sendQuickReply(context.emitter(), context.cancelled(), followupQuestion, followupOptions,
                    () -> stateStore.delete(SCENE, context.sessionId()));
        };
        // skipVectorRag=true：本处理器已自行完成 RAG 检索与回退拼装，主链路无需重复检索
        return new ChatWorkflowDispatcher.RouteResult(false, null, List.of(sys), afterFinish,
                null, support.quickReplyPayload(followupQuestion, followupOptions), true);
    }

    /**
     * 记录健康引导状态机的步骤追踪事件。
     *
     * @param context 请求上下文
     * @param step    当前步骤或追踪节点
     * @param detail  步骤详情（如主题、持续时间）
     */
    private void trace(HandlerContext context, String step, String detail) {
        traceService.event(context.userId(), context.sessionId(), "HEALTH_QA",
                "GUIDE_STEP", step, detail);
    }

    /**
     * 从工作流配置解析健康主题快捷选项。
     *
     * @return 主题选项列表；配置为空串时返回空列表
     */
    private List<WorkflowHandlerSupport.Option> parseTopics() {
        return parseOptions(workflowProperties.getGuideTopics());
    }

    /**
     * 解析逗号分隔的 {@code label|value} 配置串为快捷选项列表，忽略缺少分隔符或 label 为空的片段。
     *
     * @param raw 原始配置字符串
     * @return 解析出的选项列表
     */
    private List<WorkflowHandlerSupport.Option> parseOptions(String raw) {
        List<WorkflowHandlerSupport.Option> options = new java.util.ArrayList<>();
        for (String pair : raw.split(",")) {
            String[] kv = pair.split("\\|", 2);
            if (kv.length == 2 && StringUtils.hasText(kv[0].trim())) {
                options.add(new WorkflowHandlerSupport.Option(kv[0].trim(), kv[1].trim()));
            }
        }
        return options;
    }

    /**
     * 将用户输入匹配到预置主题：先精确匹配 label 或 value，再尝试输入非空且被 label 包含的模糊匹配。
     *
     * @param message 用户输入文本
     * @param topics  预置主题选项
     * @return 命中的主题 label；未命中或输入为 null 时返回 null
     */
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
