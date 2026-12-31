package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.HealthQaHandler;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.state.WorkflowState.ClarifyCandidate;
import com.mediwise.agent.workflow.state.WorkflowState.DrugState;
import com.mediwise.agent.workflow.state.WorkflowState.HealthState;
import com.mediwise.agent.workflow.state.WorkflowState.RouterClarifyState;
import com.mediwise.common.constant.AppConstants;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineMapper;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Agent 工作流分发器：按钮快路径优先，意图不明时通过多轮自然语言追问持续澄清直到可确定链路。
 * <p>核心原则：不做同输入二次盲分类；低置信度把问题抛给用户并累积上下文追问；状态清理只在 handler
 * 正常接管或用户明确切换后执行；分诊异常或 handler 异常均走带药品安全约束的受控分支，不裸放行主模型。</p>
 *
 * @author mediwise
 * @date 2026/12/30
 */
@Slf4j
@Component
public class ChatWorkflowDispatcher {

    /** 提示词配置，提供可配置的路由分类提示词模板。 */
    private final AgentPromptProperties promptProperties;

    /** 工作流状态存储，用于保存路由澄清状态及各板块引导状态。 */
    private final WorkflowStateStore stateStore;

    /** 工作流埋点服务，记录意图路由耗时、置信度、澄清轮次与失败原因。 */
    private final WorkflowTraceService traceService;

    /** 会话消息服务，用于读取路由分类所需的最近对话历史。 */
    private final ConversationMessageService conversationMessageService;

    /** 工作流参数配置（置信度阈值、歧义分差、兜底文案、候选数、状态 TTL 等）。 */
    private final WorkflowProperties workflowProperties;

    /** 板块处理器公共支撑，提供固定回复下发与快捷选项负载构建能力。 */
    private final WorkflowHandlerSupport support;

    /** 药品知识查询服务，多药/混合意图下优先从 MySQL 检索已审核药品候选并校验收录状态。 */
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;

    /** 用户药品档案 Mapper，按 consultMedicineId 解析用户正在咨询的药品名。 */
    private final MedicineMapper medicineMapper;

    /** 意图识别专用聊天模型（Bean 名 workflowRouterChatModel）。 */
    @Qualifier("workflowRouterChatModel")
    private final OpenAiChatModel routerChatModel;

    /** 按意图枚举索引的板块处理器表，由 Spring 注入的全部 WorkflowHandler 构建。 */
    private final Map<ChatIntent, WorkflowHandler> handlers = new EnumMap<>(ChatIntent.class);

    /** 路由兜底与澄清状态在状态存储中的场景标识。 */
    private static final String ROUTER_SCENE = "router";

    /** 会话上下文关注药品在状态存储中的场景标识（用于跨轮代词消解）。 */
    private static final String CONTEXT_DRUG_SCENE = "context_drug";

    /** 单次落库埋点 detail 的最大字符数，避免异常堆栈或超长输入撑大 TEXT 字段。 */
    private static final int MAX_TRACE_DETAIL_CHARS = 8000;

    /**
     * 构造工作流分发器，并将处理器列表按 {@link WorkflowHandler#intent()} 注册到 EnumMap。
     *
     * @param promptProperties           提示词配置
     * @param stateStore                 工作流状态存储
     * @param traceService               工作流埋点服务
     * @param conversationMessageService 会话消息服务
     * @param workflowProperties         工作流参数配置
     * @param support                    板块处理器公共支撑组件
     * @param drugKnowledgeQueryService  药品知识查询服务
     * @param routerChatModel            意图路由专用 OpenAI 聊天模型
     * @param handlerList                容器内全部板块处理器实现
     * @param medicineMapper             用户药品档案 Mapper（解析 consultMedicineId 药名）
     */
    public ChatWorkflowDispatcher(AgentPromptProperties promptProperties,
                                  WorkflowStateStore stateStore,
                                  WorkflowTraceService traceService,
                                  ConversationMessageService conversationMessageService,
                                  WorkflowProperties workflowProperties,
                                  WorkflowHandlerSupport support,
                                  DrugKnowledgeQueryService drugKnowledgeQueryService,
                                  @Qualifier("workflowRouterChatModel") OpenAiChatModel routerChatModel,
                                  List<WorkflowHandler> handlerList,
                                  MedicineMapper medicineMapper) {
        this.promptProperties = promptProperties;
        this.stateStore = stateStore;
        this.traceService = traceService;
        this.conversationMessageService = conversationMessageService;
        this.workflowProperties = workflowProperties;
        this.support = support;
        this.drugKnowledgeQueryService = drugKnowledgeQueryService;
        this.routerChatModel = routerChatModel;
        this.medicineMapper = medicineMapper;
        for (WorkflowHandler handler : handlerList) {
            handlers.put(handler.intent(), handler);
        }
    }

    /**
     * 路由结果：{@code handled=true} 表示板块已完整回复；{@code handled=false}（PASS）时由调用方继续流式问答。
     * {@code skipVectorRag=true} 时主链路不再叠加向量 RAG。
     *
     * @param handled             板块是否已完整处理本轮回复；false 时交回主对话链路生成流式回复
     * @param drugNameHint        识别出的药品名称提示，供主链路检索药品资料使用，可空
     * @param extraSystemMessages 需追加给主对话模型的额外 system 消息列表，不应为 null（可为空列表）
     * @param afterFinish         主对话流式回复完成后的回调任务，可空
     * @param drugCard            流式回复完成后下发或落库的药品卡片 JSON，可空
     * @param quickReply          流式回复完成后下发的快捷选项 JSON，可空
     * @param skipVectorRag       是否跳过主链路的向量 RAG 检索
     * @param disableWebSearch    是否强制关闭本轮联网搜索（true 时防止外部网页摘要覆盖审核药品说明书）；null 表示沿用用户开关
     * @param temperatureOverride 本轮主对话模型温度覆盖值（如药品事实问答降至 0.2）；null 表示沿用全局配置
     * @author mediwise
     * @date 2026/12/31
     */
    public record RouteResult(boolean handled,
                              String drugNameHint,
                              List<JSONObject> extraSystemMessages,
                              Runnable afterFinish,
                              JSONObject drugCard,
                              JSONObject quickReply,
                              boolean skipVectorRag,
                              Boolean disableWebSearch,
                              Double temperatureOverride) {
        /**
         * 创建 7 参数兼容路由结果（不指定联网开关覆盖与温度覆盖）。
         *
         * @param handled             板块是否已完整处理本轮回复
         * @param drugNameHint        识别出的药品名称提示，可空
         * @param extraSystemMessages 额外 system 消息列表
         * @param afterFinish         主对话流式回复完成后的回调任务，可空
         * @param drugCard            流式回复完成后下发或落库的药品卡片 JSON，可空
         * @param quickReply          流式回复完成后下发的快捷选项 JSON，可空
         * @param skipVectorRag       是否跳过主链路的向量 RAG 检索
         */
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish,
                           JSONObject drugCard,
                           JSONObject quickReply,
                           boolean skipVectorRag) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, drugCard, quickReply, skipVectorRag, null, null);
        }
        /**
         * 创建不跳过向量 RAG 的路由结果。
         *
         * @param handled             板块是否已完整处理本轮回复
         * @param drugNameHint        识别出的药品名称提示，可空
         * @param extraSystemMessages 额外 system 消息列表
         * @param afterFinish         主对话流式回复完成后的回调任务，可空
         * @param drugCard            流式回复完成后下发或落库的药品卡片 JSON，可空
         * @param quickReply          流式回复完成后下发的快捷选项 JSON，可空
         */
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish,
                           JSONObject drugCard,
                           JSONObject quickReply) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, drugCard, quickReply, false);
        }

        /**
         * 创建仅携带药品提示与上下文、不附加卡片或快捷选项的路由结果。
         *
         * @param handled             板块是否已完整处理本轮回复
         * @param drugNameHint        识别出的药品名称提示，可空
         * @param extraSystemMessages 额外 system 消息列表
         * @param afterFinish         主对话流式回复完成后的回调任务，可空
         */
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, null, null, false);
        }

        /**
         * 构造交回主对话链路处理的 PASS 结果（不带额外安全约束时使用；分诊/处理器异常请用 guardedPass）。
         *
         * @return {@code handled=false} 的标准 PASS 路由结果
         */
        public static RouteResult pass() {
            return new RouteResult(false, null, List.of(), null);
        }
    }

    /**
     * 工作流输出通道：由 SSE 发射器适配，隔离板块处理器对具体传输层的依赖。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    public interface WorkflowEmitter {

        /**
         * 发送带事件名的 SSE 事件。
         *
         * @param name 事件名称
         * @param json 事件 JSON 文本
         * @throws Exception 底层发射器发送失败时抛出
         */
        void sendEvent(String name, String json) throws Exception;

        /**
         * 发送不带自定义事件名的默认 SSE 数据帧。
         *
         * @param json 消息 JSON 文本
         * @throws Exception 底层发射器发送失败时抛出
         */
        void sendData(String json) throws Exception;

        /**
         * 结束输出通道并关闭底层发射器。
         */
        void complete();
    }

    /**
     * 将 Spring {@link SseEmitter} 适配为 {@link WorkflowEmitter}。
     *
     * @param emitter   Spring SSE 发射器
     * @param cancelled 客户端断连或任务取消标记；为 true 时忽略后续发送
     * @return 带取消检查与关闭异常保护的 WorkflowEmitter 实现
     */
    public static WorkflowEmitter sseEmitter(SseEmitter emitter, AtomicBoolean cancelled) {
        return new WorkflowEmitter() {
            /**
             * {@inheritDoc}
             * <p>实现：仅在 {@code cancelled} 为 false 时调用底层 {@link SseEmitter#send} 发送命名事件。</p>
             */
            @Override
            public void sendEvent(String name, String json) throws Exception {
                if (!cancelled.get()) {
                    emitter.send(SseEmitter.event().name(name).data(json));
                }
            }

            /**
             * {@inheritDoc}
             * <p>实现：仅在 {@code cancelled} 为 false 时发送默认数据帧。</p>
             */
            @Override
            public void sendData(String json) throws Exception {
                if (!cancelled.get()) {
                    emitter.send(SseEmitter.event().data(json));
                }
            }

            /**
             * {@inheritDoc}
             * <p>实现：捕获并忽略关闭异常，避免已完成或已断开的 SSE 连接重复关闭时报错。</p>
             */
            @Override
            public void complete() {
                try {
                    emitter.complete();
                } catch (Exception ignore) {
                    // 忽略重复关闭或连接已断开异常
                }
            }
        };
    }

    /**
     * 工作流入口：在流式任务线程内同步执行（含意图识别模型的阻塞调用）。
     * <p>执行优先级：显式 actionId 快路径 → 已有路由澄清态续问 → 活跃业务表单按钮命中 → 入口药品强信号 →
     * 单次 LLM 分类（高分直接路由/多意图处理，低分进入向用户追问循环）。任何异常均落入受控降级分支并完整埋点。</p>
     *
     * @param userId          用户 id，用于限流键、埋点与板块处理器上下文
     * @param session         当前 AI 会话实体
     * @param request         本轮聊天请求（含原始消息、actionId、入口药品 id 等）
     * @param emitter         工作流输出通道
     * @param cancelled       取消标记，透传给板块处理器与固定回复下发逻辑
     * @param reqMsgId        本轮用户消息预留 id
     * @param respMsgId       本轮 AI 回复预留 id
     * @param rateCountBefore 进入工作流前的 Redis 限流计数原值，null 表示此前无计数窗口
     * @return 路由结果；{@code handled=true} 表示已处理完毕，false 时由主链路继续流式问答
     */
    public RouteResult dispatch(String userId,
                                AiChatSession session,
                                AiChatSendRequest request,
                                WorkflowEmitter emitter,
                                AtomicBoolean cancelled,
                                int reqMsgId,
                                int respMsgId,
                                String rateCountBefore) {
        long startedAt = System.currentTimeMillis();
        RouteScope scope = new RouteScope(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                AppConstants.REDIS_RATE_AI_CHAT + userId, rateCountBefore, startedAt);
        RouteTrace trace = new RouteTrace();
        RouteResult result;
        try {
            result = doDispatch(scope, trace);
        } catch (Exception e) {
            log.error("工作流分发未预期异常，走安全降级: session={}", session.getId(), e);
            trace.errorReason = abbreviate(e.getClass().getSimpleName() + ":" + e.getMessage(), 200);
            trace.routeSource = "DISPATCH_EXCEPTION_SAFE";
            trace.passReason = "DISPATCH_EXCEPTION";
            result = guardedPass(scope, List.of(), "分发过程出现异常，请谨慎回答并遵守医疗安全约束。", trace);
        }
        trace.finish(traceService, scope, result, System.currentTimeMillis() - startedAt);
        return result;
    }

    /**
     * 工作流主干分发逻辑，按优先级依次短路执行各路由策略。
     *
     * @param scope 本轮路由上下文参数集合
     * @param trace 本轮链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult doDispatch(RouteScope scope, RouteTrace trace) {
        String text = scope.request().getMessage() == null ? "" : scope.request().getMessage().trim();
        String contextDrugName = resolveContextDrugName(scope);
        trace.contextDrugName = contextDrugName;
        String actionId = scope.request().getActionId() == null ? "" : scope.request().getActionId().trim();

        // 1. 显式 actionId 快路径（新版客户端回传按钮动作标识，或澄清候选标识）
        if (StringUtils.hasText(actionId)) {
            RouteResult actionResult = handleActionId(scope, actionId, contextDrugName, trace);
            if (actionResult != null) {
                return actionResult;
            }
        }

        // 2. 上一轮已进入意图澄清态：续问澄清循环（用户自由补充不丢，未确定就继续问）
        RouterClarifyState clarifyState = loadPendingClarify(scope.session().getId());
        if (clarifyState != null) {
            return handleClarifyTurn(scope, clarifyState, contextDrugName, trace);
        }

        // 3. 活跃业务引导中的预置按钮命中：零 LLM 直接回原板块
        ChatIntent sceneButtonIntent = matchActiveSceneButton(text, scope.session().getId());
        if (sceneButtonIntent != null) {
            trace.routeSource = "ACTIVE_SCENE_BUTTON";
            String buttonDrugHint = contextDrugName;
            String handoffSummary = null;
            if (sceneButtonIntent == ChatIntent.REMINDER_SETUP) {
                // 若从健康咨询 FOLLOWUP 卡片跳入提醒，携带健康主题背景给提醒 Agent 参考
                String healthRaw = safeStateGet(HealthQaHandler.SCENE, scope.session().getId());
                if (StringUtils.hasText(healthRaw)) {
                    try {
                        HealthState hs = HealthState.from(healthRaw);
                        if (StringUtils.hasText(hs.topic) || StringUtils.hasText(hs.query)) {
                            handoffSummary = "用户刚在健康咨询中讨论「" + abbreviate(hs.topic, 30)
                                    + (StringUtils.hasText(hs.duration) ? "（持续" + abbreviate(hs.duration, 20) + "）" : "")
                                    + "」，点击了「设置用药提醒」。请询问或核对用户想为哪种药设置提醒（结合药箱 listMedicines 中的药品），不要凭空编造药品名。";
                        }
                    } catch (Exception ignore) {
                        // 健康状态非标准时按普通提醒处理
                    }
                }
            }
            return invokeHandler(scope, sceneButtonIntent, buttonDrugHint, handoffSummary, null, trace);
        }

        // 4. 入口携带 libraryId 且问题简短/含代指词：结合上下文药品直接判药品咨询（非提醒诉求）
        if (scope.request().getLibraryId() != null && StringUtils.hasText(contextDrugName)
                && !containsAny(text, "提醒", "闹钟") && isShortOrDeictic(text)) {
            trace.routeSource = "CONTEXT_DRUG";
            return routeResolved(scope, new IntentResult(List.of(ChatIntent.DRUG_CONSULT), List.of(contextDrugName),
                            1.0, 0.0, 1.0, Map.of(), false, "", List.of()),
                    contextDrugName, "", null, trace);
        }

        // 5. 正常单次 LLM 分类；异常走受控降级，不裸 PASS
        IntentResult intent;
        try {
            intent = classify(scope, text, null, contextDrugName, trace);
        } catch (Exception e) {
            trace.errorReason = abbreviate(e.getMessage(), 200);
            return handleClassifyFailure(scope, contextDrugName, trace, e);
        }
        return resolveAfterClassify(scope, intent, contextDrugName, "", text, trace);
    }

    /**
     * 分类完成后的统一分支：达标路由；低分且有活跃业务引导回原引导；否则进入向用户追问澄清。
     *
     * @param scope           本轮路由上下文
     * @param intent          单次分类结果；模型输出无法解析时为 null
     * @param contextDrugName 会话关联药品名（可空）
     * @param contextSummary  澄清汇总背景（非澄清首轮为空串）
     * @param rawText         用户原始输入文本
     * @param trace           链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult resolveAfterClassify(RouteScope scope, IntentResult intent, String contextDrugName,
                                             String contextSummary, String rawText, RouteTrace trace) {
        if (intent != null) {
            trace.confidence = intent.confidence();
            trace.margin = intent.margin();
            traceService.event(scope.userId(), scope.session().getId(),
                    intent.primary() == null ? "UNCERTAIN" : intent.primary().name(),
                    "ROUTER_CONFIDENCE", String.valueOf(intent.confidence()),
                    JSONUtil.createObj().set("top1", intent.confidence()).set("margin", intent.margin())
                            .set("scores", intent.scores()).set("intents", namesOfIntents(intent.allIntents()))
                            .toString());
        }
        if (isConfident(intent)) {
            return routeResolved(scope, intent, contextDrugName, contextSummary, null, trace);
        }
        // 低置信但正处于某业务引导中：短补充优先回原板块，不跳入全局路由追问打断表单
        ChatIntent active = activeSceneIntent(scope.session().getId());
        if (active != null && !StringUtils.hasText(contextSummary)) {
            trace.routeSource = "ACTIVE_SCENE_FALLBACK";
            return invokeHandler(scope, active, null, null, null, trace);
        }
        return askClarify(scope, intent, contextDrugName, "LOW_CONFIDENCE", trace);
    }

    /**
     * 处理携带明确 actionId 的请求：解析目标意图或澄清候选后直接分发，跳过意图识别模型。
     *
     * @param scope           本轮路由上下文
     * @param actionId        非空动作标识
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器
     * @return 已接管的路由结果；无法识别 actionId 时返回 null 继续正常流程
     */
    private RouteResult handleActionId(RouteScope scope, String actionId, String contextDrugName, RouteTrace trace) {
        if ("ROUTER_EXIT".equals(actionId) || "CLARIFY_EXIT".equals(actionId)) {
            return handleClarifyExit(scope, loadClarifyOrEmpty(scope.session().getId()), contextDrugName, trace);
        }
        if (actionId.startsWith("CLARIFY_CANDIDATE:")) {
            RouterClarifyState pending = loadPendingClarify(scope.session().getId());
            int idx = parseIndexAfterColon(actionId);
            if (pending != null && idx >= 0 && idx < pending.candidates.size()) {
                return routeClarifyCandidate(scope, pending, pending.candidates.get(idx), contextDrugName, trace);
            }
        }
        ChatIntent target = resolveActionTargetIntent(actionId);
        if (target == null) {
            return null;
        }
        RouterClarifyState pending = loadPendingClarify(scope.session().getId());
        List<String> mergedDrugs = new ArrayList<>();
        if (pending != null) {
            mergedDrugs.addAll(pending.drugNames);
        }
        String summary = StringUtils.hasText(scope.request().getActionQuery())
                ? scope.request().getActionQuery() : null;
        trace.routeSource = "BUTTON_ACTION";
        IntentResult r = new IntentResult(List.of(target), mergedDrugs, 1.0, 0.0, 1.0, Map.of(), false, "", List.of());
        return routeResolved(scope, r, contextDrugName, summary == null ? "" : summary, null, trace);
    }

    /**
     * 将业务动作标识映射为目标意图枚举。
     *
     * @param actionId 非空动作标识，支持枚举名、{@code ROUTER_PICK:枚举名} 及预置业务按钮动作 ID
     * @return 目标意图；未识别时返回 null
     */
    private ChatIntent resolveActionTargetIntent(String actionId) {
        if (actionId.startsWith("ROUTER_PICK:")) {
            return parseIntentEnum(actionId.substring("ROUTER_PICK:".length()));
        }
        ChatIntent direct = parseIntentEnum(actionId);
        if (direct != null) {
            return direct;
        }
        return switch (actionId) {
            case "REMINDER_CONFIRM", "REMINDER_REEDIT", "REMINDER_CANCEL",
                 "REMINDER_DELETE_CONFIRM", "REMINDER_DELETE_CANCEL" -> ChatIntent.REMINDER_SETUP;
            case "DRUG_NO_MATCH", "DRUG_CANDIDATE" -> ChatIntent.DRUG_CONSULT;
            default -> null;
        };
    }

    // ---------------------------------------------------------------- 多轮澄清循环

    /**
     * 读取处于 pending=true 的路由澄清状态；无有效状态或 JSON 损坏时返回 null。
     *
     * @param sessionId 会话 id
     * @return 待处理的澄清状态；无待处理状态时返回 null
     */
    private RouterClarifyState loadPendingClarify(Long sessionId) {
        String raw = safeStateGet(ROUTER_SCENE, sessionId);
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            RouterClarifyState s = RouterClarifyState.from(raw);
            return s.pending ? s : null;
        } catch (Exception e) {
            log.warn("router 澄清状态解析失败，清理旧状态: session={}", sessionId);
            safeStateDelete(ROUTER_SCENE, sessionId);
            return null;
        }
    }

    /**
     * 读取路由状态，异常时不阻断主流程；若存在且缺字段则返回空状态兜底对象。
     *
     * @param sessionId 会话 id
     * @return 非 null 的澄清状态
     */
    private RouterClarifyState loadClarifyOrEmpty(Long sessionId) {
        RouterClarifyState s = loadPendingClarify(sessionId);
        if (s != null) {
            return s;
        }
        RouterClarifyState empty = new RouterClarifyState();
        empty.pending = false;
        return empty;
    }

    /**
     * 处理澄清状态下的一轮用户输入：候选按钮直达；主动退出直接答；自由补充合并上下文后复判一次，
     * 达标即分发，仍不明确则生成不重复的新问题继续追问。
     *
     * @param scope           本轮路由上下文
     * @param state           上一轮的澄清状态
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult handleClarifyTurn(RouteScope scope, RouterClarifyState state,
                                          String contextDrugName, RouteTrace trace) {
        String text = scope.request().getMessage() == null ? "" : scope.request().getMessage().trim();
        state.pending = true;
        trace.clarifyRound = state.askedQuestions.size() + 1;

        // 1. 命中上一轮下发的候选按钮（旧客户端回传 label/value 文本）
        for (ClarifyCandidate c : state.candidates) {
            if (c != null && (text.equals(c.label) || text.equals(c.query))) {
                return routeClarifyCandidate(scope, state, c, contextDrugName, trace);
            }
        }

        // 2. 用户明确不想再被追问：清澄清态，带安全约束直接回答已补充的原始诉求
        if (isClarifyExitText(text)) {
            return handleClarifyExit(scope, state, contextDrugName, trace);
        }

        // 3. 自由文本补充：追加进 utterances，绝不覆盖 original 或丢弃新输入
        if (StringUtils.hasText(text)) {
            if (state.utterances.isEmpty() || !text.equals(state.utterances.get(state.utterances.size() - 1))) {
                state.utterances.add(text);
            }
            while (state.utterances.size() > 12) {
                state.utterances.remove(0);
            }
        }

        IntentResult intent;
        try {
            intent = classify(scope, text, state, contextDrugName, trace);
        } catch (Exception e) {
            trace.errorReason = abbreviate(e.getMessage(), 200);
            return keepClarifyOnFailure(scope, state, contextDrugName, "EXCEPTION", e.getMessage(), trace);
        }
        if (intent == null) {
            return keepClarifyOnFailure(scope, state, contextDrugName, "PARSE_NULL", "模型输出非 JSON 或为空", trace);
        }

        trace.confidence = intent.confidence();
        trace.margin = intent.margin();
        List<String> localDrugs = extractLocalDrugNames(text);
        state.drugNames = mergeStrings(state.drugNames, intent.drugNames(), localDrugs, 6);

        if (isConfident(intent)) {
            // 已达成路由判断：立即退出澄清态并删除 router pending，后续由业务 handler 接管（异常回退也不再回到追问）
            safeStateDelete(ROUTER_SCENE, scope.session().getId());
            trace.clarifyEvent = "CLARIFY_RESOLVED";
            trace.routeSource = "LLM_CLASSIFY_CLARIFIED";
            String summary = buildUtteranceSummary(state.utterances);
            return routeResolved(scope, intent, contextDrugName, summary, null, trace);
        }
        saveClarify(scope.session().getId(), state);

        // 仍无法判断：优先用模型新追问；为空或与历史问题重复时改用本地递进式追问，杜绝死重复
        String q = intent.clarifyQuestion();
        boolean repeated = isRepeatedQuestion(q, state.askedQuestions);
        if (!StringUtils.hasText(q) || repeated) {
            q = buildProgressiveFallbackQuestion(state, intent, text);
        }
        List<ClarifyCandidate> candidates = (!repeated && StringUtils.hasText(intent.clarifyQuestion())
                && intent.candidates() != null && !intent.candidates().isEmpty())
                ? intent.candidates() : defaultCandidatesFromIntents(intent.allIntents());

        state.lastQuestion = q;
        state.askedQuestions.add(q);
        while (state.askedQuestions.size() > 10) {
            state.askedQuestions.remove(0);
        }
        state.candidates = candidates;
        saveClarify(scope.session().getId(), state);
        trace.clarifyEvent = "CLARIFY_CONTINUE";
        trace.routeSource = "CLARIFY_CONTINUE";
        traceService.event(scope.userId(), scope.session().getId(), "ROUTER_CLARIFY",
                "ROUTER_CLARIFY", "CLARIFY_CONTINUE",
                JSONUtil.createObj().set("round", trace.clarifyRound).set("utterances", state.utterances)
                        .set("question", q).set("top1", intent.confidence()).set("margin", intent.margin())
                        .toString());
        sendClarifyReply(scope, q, candidates);
        trace.intentLabel = intent.primary() == null ? "UNCERTAIN" : intent.primary().name();
        return new RouteResult(true, firstNonBlankOrNull(state.drugNames), List.of(), null);
    }

    /**
     * 用户点选澄清候选：候选 query 已补全语义，直接携带预期意图分发；无预期意图时转为完整语义分类。
     *
     * @param scope           本轮路由上下文
     * @param state           当前澄清状态
     * @param c               被点中的候选方向
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult routeClarifyCandidate(RouteScope scope, RouterClarifyState state, ClarifyCandidate c,
                                              String contextDrugName, RouteTrace trace) {
        String query = StringUtils.hasText(c.query) ? c.query.trim() : c.label;
        List<String> utterances = new ArrayList<>(state.utterances);
        utterances.add(query);
        List<String> drugs = mergeStrings(state.drugNames, extractLocalDrugNames(query), List.of(), 6);
        ChatIntent intent = parseIntentEnum(c.intent);
        trace.routeSource = "CLARIFY_CANDIDATE";
        trace.clarifyEvent = "CLARIFY_RESOLVED";
        if (intent != null) {
            safeStateDelete(ROUTER_SCENE, scope.session().getId());
            IntentResult r = new IntentResult(List.of(intent), drugs, 1.0, 0.0, 1.0, Map.of(), false, "", List.of());
            AiChatSendRequest copied = copyRequestWithMessage(scope.request(), query);
            return routeResolved(scope, r, contextDrugName, String.join("；", utterances), copied, trace);
        }
        IntentResult classified;
        try {
            classified = classify(scope, query, state, contextDrugName, trace);
        } catch (Exception e) {
            return handleClassifyFailure(scope, contextDrugName, trace, e);
        }
        if (isConfident(classified)) {
            safeStateDelete(ROUTER_SCENE, scope.session().getId());
            return routeResolved(scope, classified, contextDrugName, String.join("；", utterances), null, trace);
        }
        state.utterances = utterances;
        return askClarify(scope, classified, contextDrugName, "CLARIFY_CANDIDATE_RECHECK", trace);
    }

    /**
     * 用户主动终止追问：清理 router 状态，携带全部澄清补充与安全约束交由主链路直接回答。
     *
     * @param scope           本轮路由上下文
     * @param state           当前澄清状态
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器
     * @return 带安全约束与补充背景的放行结果
     */
    private RouteResult handleClarifyExit(RouteScope scope, RouterClarifyState state,
                                          String contextDrugName, RouteTrace trace) {
        safeStateDelete(ROUTER_SCENE, scope.session().getId());
        trace.routeSource = "CLARIFY_USER_EXIT";
        trace.clarifyEvent = "CLARIFY_USER_EXIT";
        trace.intentLabel = "CHITCHAT";
        trace.passReason = "USER_SKIP_CLARIFY";
        List<String> drugs = mergeStrings(state.drugNames, extractLocalDrugNames(String.join(" ", state.utterances)),
                List.of(), 6);
        String bg = state.utterances.isEmpty()
                ? scope.request().getMessage()
                : String.join("；", state.utterances) + "（最新补充：" + scope.request().getMessage() + "）";
        return guardedPass(scope, drugs,
                "用户不希望继续被追问，请直接结合以下多轮补充信息回答其最初诉求（不要再重复追问同一问题）：「"
                        + abbreviate(bg, 300) + "」。", trace);
    }

    /**
     * 澄清途中分类异常或解析失败：保留并持久化用户已补充内容，继续发降级追问而不是丢状态或裸放行。
     *
     * @param scope           本轮路由上下文
     * @param state           已追加最新补充的澄清状态
     * @param contextDrugName 会话关联药品名（可空，保留参数供扩展）
     * @param kind            失败类别标记（EXCEPTION 或 PARSE_NULL）
     * @param reason          失败原因摘要
     * @param trace           链路追踪累积器
     * @return 本轮已下发的固定追问回复
     */
    private RouteResult keepClarifyOnFailure(RouteScope scope, RouterClarifyState state, String contextDrugName,
                                             String kind, String reason, RouteTrace trace) {
        String q = workflowProperties.getRouterClarifyRetryPrompt();
        if (q.equals(state.lastQuestion)) {
            q = "换个角度确认一下：你想问的是某个具体药品怎么吃/有什么副作用，还是身体不适怎么调理，或者是设置吃药提醒？";
        }
        state.lastQuestion = q;
        state.askedQuestions.add(q);
        state.candidates = defaultCandidatesFromIntents(List.of(ChatIntent.DRUG_CONSULT, ChatIntent.HEALTH_QA,
                ChatIntent.REMINDER_SETUP, ChatIntent.CHITCHAT));
        saveClarify(scope.session().getId(), state);
        trace.routeSource = "CLARIFY_EXCEPTION_KEEP";
        trace.clarifyEvent = "CLARIFY_EXCEPTION_KEEP";
        trace.errorReason = abbreviate(reason, 200);
        trace.intentLabel = "UNCERTAIN";
        traceService.event(scope.userId(), scope.session().getId(), "UNCERTAIN", "ROUTER_FALLBACK",
                kind, JSONUtil.createObj().set("reason", abbreviate(reason, 300))
                        .set("utterances", state.utterances).set("raw", abbreviate(trace.rawSnippet, 500)).toString());
        sendClarifyReply(scope, q, state.candidates);
        return new RouteResult(true, firstNonBlankOrNull(state.drugNames), List.of(), null);
    }

    /**
     * 首次因低置信/无法解析进入澄清：保存初始 utterances 与候选，下发模型定制的自然语言追问。
     *
     * @param scope           本轮路由上下文
     * @param intent          分类结果（低分或 null）
     * @param contextDrugName 会话关联药品名（可空）
     * @param reason          进入澄清原因
     * @param trace           链路追踪累积器
     * @return 本轮已下发的固定追问回复
     */
    private RouteResult askClarify(RouteScope scope, IntentResult intent, String contextDrugName,
                                   String reason, RouteTrace trace) {
        String q = intent != null && StringUtils.hasText(intent.clarifyQuestion())
                ? intent.clarifyQuestion() : defaultFirstClarifyQuestion(contextDrugName);
        List<ClarifyCandidate> candidates = intent != null && intent.candidates() != null && !intent.candidates().isEmpty()
                ? intent.candidates() : defaultCandidatesFromIntents(intent != null ? intent.allIntents() : List.of());
        List<String> drugs = intent != null ? new ArrayList<>(intent.drugNames()) : new ArrayList<>();
        drugs.addAll(extractLocalDrugNames(scope.request().getMessage()));
        RouterClarifyState state = new RouterClarifyState();
        state.pending = true;
        if (StringUtils.hasText(scope.request().getMessage())) {
            state.utterances.add(scope.request().getMessage().trim());
        }
        state.lastQuestion = q;
        state.askedQuestions.add(q);
        state.candidates = candidates;
        state.drugNames = mergeStrings(drugs, List.of(), List.of(), 6);
        saveClarify(scope.session().getId(), state);

        trace.routeSource = "CLARIFY_START";
        trace.clarifyEvent = "CLARIFY_START";
        trace.clarifyRound = 1;
        trace.intentLabel = intent != null && intent.primary() != null ? intent.primary().name() : "UNCERTAIN";
        traceService.event(scope.userId(), scope.session().getId(), trace.intentLabel, "ROUTER_CLARIFY",
                "CLARIFY_START", JSONUtil.createObj().set("reason", reason).set("question", q)
                        .set("top1", trace.confidence).set("margin", trace.margin).toString());
        sendClarifyReply(scope, q, candidates);
        return new RouteResult(true, firstNonBlankOrNull(state.drugNames), List.of(), null);
    }

    /**
     * 持久化路由澄清状态（每次写入刷新 TTL）。
     *
     * @param sessionId 会话 id
     * @param state     待保存的澄清状态
     */
    private void saveClarify(Long sessionId, RouterClarifyState state) {
        try {
            stateStore.put(ROUTER_SCENE, sessionId, state.serialize(), workflowProperties.getGuideStateTtlMinutes());
        } catch (Exception e) {
            log.warn("保存路由澄清状态失败: session={}, err={}", sessionId, e.getMessage());
        }
    }

    /**
     * 通过固定回复协议下发澄清问题，并同步推送候选快捷按钮与落库 quick_reply UI。
     *
     * @param scope      本轮路由上下文
     * @param question   澄清问题正文
     * @param candidates 候选方向列表
     */
    private void sendClarifyReply(RouteScope scope, String question, List<ClarifyCandidate> candidates) {
        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        int idx = 0;
        for (ClarifyCandidate c : candidates) {
            if (c != null && StringUtils.hasText(c.label)) {
                options.add(new WorkflowHandlerSupport.Option(c.label, c.label, "CLARIFY_CANDIDATE:" + idx));
            }
            idx++;
        }
        support.sendFixedReply(scope.userId(), scope.session(), scope.request(), scope.emitter(), scope.cancelled(),
                scope.reqMsgId(), scope.respMsgId(), question,
                scope.rateKey(), scope.rateCountBefore(),
                () -> support.sendQuickReply(scope.emitter(), scope.cancelled(), question, options,
                        () -> stateStore.delete(ROUTER_SCENE, scope.session().getId())),
                support.quickReplyPayload(question, options));
    }

    /**
     * 生成模型未给出追问或重复旧追问时的本地递进式兜底问题，结合用户刚补充的内容与剩余候选意图收窄方向。
     *
     * @param state  当前澄清状态
     * @param intent 本轮分类结果
     * @param text   用户最新补充文本
     * @return 不与上一轮重复的新追问文本
     */
    private String buildProgressiveFallbackQuestion(RouterClarifyState state, IntentResult intent, String text) {
        String latest = abbreviate(text, 30);
        List<ChatIntent> intents = intent.allIntents() == null ? List.of() : intent.allIntents();
        String q;
        if (intents.contains(ChatIntent.DRUG_CONSULT) && intents.contains(ChatIntent.HEALTH_QA)) {
            q = "明白了一些（你刚提到「" + latest + "」）。为了准确帮到你，想确认一下：你更想问具体药品的用法或副作用，"
                    + "还是想了解身体不适的日常护理和调理方法？";
        } else if (intents.contains(ChatIntent.REMINDER_SETUP)) {
            q = "关于「" + latest + "」，你是想让我帮你设置或修改吃药提醒的时间，还是想先了解相关的用药知识？";
        } else {
            q = "还想多确认一点（已记录你说的「" + abbreviate(String.join("、", state.utterances), 40) + "」）："
                    + "你是希望解决身体不舒服的调理问题、咨询具体药品，还是处理吃药提醒？";
        }
        if (q.equals(state.lastQuestion)) {
            q = "还差最后一点信息就能准确帮你了：你说的「" + latest + "」主要是关于「吃药」本身，还是「症状调理」或「提醒设置」呢？";
        }
        return q;
    }

    /**
     * 构造首次澄清且模型未给追问时的默认问题；有上下文药品时围绕该药提问。
     *
     * @param contextDrugName 会话关联药品名（可空）
     * @return 兜底首问文案
     */
    private String defaultFirstClarifyQuestion(String contextDrugName) {
        if (StringUtils.hasText(contextDrugName)) {
            return "你是想继续了解「" + contextDrugName + "」的用法或注意事项，还是刚说的这句话指的是别的情况？"
                    + "能再补充一点具体需求吗？";
        }
        return workflowProperties.getRouterFallbackPrompt();
    }

    /**
     * 当模型未给出 candidates 时，按识别到的意图集合生成默认候选（最多 4 个，覆盖常见歧义方向）。
     *
     * @param intents 模型给出的候选意图列表（可空）
     * @return 非空候选方向列表
     */
    private List<ClarifyCandidate> defaultCandidatesFromIntents(List<ChatIntent> intents) {
        LinkedHashSet<ChatIntent> ordered = new LinkedHashSet<>();
        if (intents != null) {
            ordered.addAll(intents);
        }
        if (ordered.size() < 2) {
            ordered.add(ChatIntent.DRUG_CONSULT);
            ordered.add(ChatIntent.HEALTH_QA);
            ordered.add(ChatIntent.REMINDER_SETUP);
        }
        if (ordered.size() < 4) {
            ordered.add(ChatIntent.CHITCHAT);
        }
        List<ClarifyCandidate> result = new ArrayList<>();
        for (ChatIntent it : ordered) {
            ClarifyCandidate c = new ClarifyCandidate();
            c.intent = it.name();
            switch (it) {
                case DRUG_CONSULT -> {
                    c.label = "咨询具体药品";
                    c.query = "我想咨询具体药品的用法用量、副作用或注意事项";
                }
                case HEALTH_QA -> {
                    c.label = "了解身体不适调理";
                    c.query = "我想了解身体不适或症状的日常护理与调理方法";
                }
                case REMINDER_SETUP -> {
                    c.label = "设置/管理吃药提醒";
                    c.query = "我想设置、修改或查询用药提醒";
                }
                case CHITCHAT -> {
                    c.label = "其他问题或随便聊聊";
                    c.query = "我想随便聊聊或问一个非医药类的问题";
                }
                default -> {
                    c.label = it.name();
                    c.query = c.label;
                }
            }
            result.add(c);
        }
        return result;
    }

    // ---------------------------------------------------------------- 路由执行与状态清理

    /**
     * 对已达成分发的意图集合执行调度：含提醒的多意图优先不丢提醒，进入提醒流程；
     * 药品+健康混合或多药问题走多药 MySQL 校验合并上下文；其余派发给对应板块 handler。
     *
     * @param scope           本轮路由上下文
     * @param intent          已达标的分类结果
     * @param contextDrugName 会话关联药品名（可空）
     * @param contextSummary  多轮澄清汇总背景（可空）
     * @param requestOverride 候选直达时需替换 message 为完整 query 的请求副本；为空则用原始请求
     * @param trace           链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult routeResolved(RouteScope scope, IntentResult intent, String contextDrugName,
                                      String contextSummary, AiChatSendRequest requestOverride, RouteTrace trace) {
        List<String> drugs = mergeStrings(intent.drugNames(),
                extractLocalDrugNames(requestOverride != null ? requestOverride.getMessage() : scope.request().getMessage()),
                List.of(), 6);
        if (drugs.isEmpty() && intent.allIntents() != null && intent.allIntents().contains(ChatIntent.DRUG_CONSULT)
                && StringUtils.hasText(contextDrugName)) {
            drugs.add(contextDrugName);
        }
        String drugNameHint = firstNonBlankOrNull(drugs);
        if (StringUtils.hasText(drugNameHint) && intent.drugNames() != null && !intent.drugNames().isEmpty()) {
            rememberContextDrug(scope.session().getId(), null, drugNameHint);
        }

        List<ChatIntent> intents = intent.allIntents() == null ? List.of() : intent.allIntents();
        boolean hasReminder = intents.contains(ChatIntent.REMINDER_SETUP);
        boolean hasDrug = intents.contains(ChatIntent.DRUG_CONSULT);
        boolean hasHealth = intents.contains(ChatIntent.HEALTH_QA);

        // 含提醒的混合诉求：提醒绝不被混合问答吞掉，优先进入提醒 handler 设置/确认流程；
        // 同时把同句药品/健康诉求写进提醒 Agent 的交接背景，避免提醒侧固定接管后另一半问题凭空消失
        if (hasReminder && (hasDrug || hasHealth) && intents.size() >= 2) {
            trace.routeSource = "MIXED_REMINDER_FIRST";
            traceService.event(scope.userId(), scope.session().getId(), "MIXED", "ROUTER_CONFIDENCE",
                    String.valueOf(intent.confidence()), intents.toString());
            List<JSONObject> extra = new ArrayList<>();
            extra.add(buildMixedPrompt(scope, drugs, intent.confidence(), true));
            String otherAsk = "用户本轮除设置提醒外，原话还包含药品/健康咨询诉求（原话：「"
                    + abbreviate(scope.request().getMessage(), 120) + "」）。请先专注完成提醒流程，"
                    + "并在合适时机用一句话提示用户：提醒确认好后可以继续问我刚才提到的用药或健康问题，"
                    + "在未核对药品资料前不要自行给出具体剂量或同服结论。";
            String reminderContext = StringUtils.hasText(contextSummary)
                    ? contextSummary + "；" + otherAsk : otherAsk;
            return invokeHandler(scope, ChatIntent.REMINDER_SETUP, drugNameHint, reminderContext,
                    requestOverride, trace, extra, drugs);
        }

        // 药品+健康混合，或主意图确为药品咨询的多药同句问题：逐药校验收录状态后合并作答；
        // 非药品意图（如闲聊/纯健康）即使顺带出现药名也不强行拉入药品多药分支
        if ((hasDrug && hasHealth) || (hasDrug && drugs.size() >= 2)) {
            trace.intentLabel = "MIXED";
            trace.routeSource = "MIXED_QUERY";
            traceService.event(scope.userId(), scope.session().getId(), "MIXED", "ROUTER_CONFIDENCE",
                    String.valueOf(intent.confidence()), intents.toString());
            JSONObject sys = buildMixedPrompt(scope, drugs, intent.confidence(), false);
            List<JSONObject> sysList = new ArrayList<>();
            sysList.add(sys);
            if (StringUtils.hasText(contextSummary)) {
                sysList.add(buildContextSummaryMessage(contextSummary));
            }
            // 直接交主链路合并作答前清理残留澄清态与旧板块表单，避免下一轮短回复被旧表单状态劫持
            clearOtherScenesAfterSuccess(scope.session().getId(), ChatIntent.CHITCHAT);
            return new RouteResult(false, drugNameHint, sysList, null, null, null, false, true, 0.2);
        }

        ChatIntent chosen = intent.primary();
        return invokeHandler(scope, chosen, drugNameHint, contextSummary, requestOverride, trace, List.of(), drugs);
    }

    /**
     * 调用指定板块处理器；正常返回后清理其他冲突板块状态（含 router 态），抛异常则保留原状态并返回带安全约束的 PASS。
     *
     * @param scope           本轮路由上下文
     * @param intent          目标板块意图
     * @param drugNameHint    药品提示（可空）
     * @param contextSummary  多轮澄清汇总背景（可空）
     * @param requestOverride 覆盖请求（可空）
     * @param trace           链路追踪累积器
     * @return 本轮路由结果
     */
    private RouteResult invokeHandler(RouteScope scope, ChatIntent intent, String drugNameHint, String contextSummary,
                                      AiChatSendRequest requestOverride, RouteTrace trace) {
        return invokeHandler(scope, intent, drugNameHint, contextSummary, requestOverride, trace, List.of(),
                drugNameHint == null ? List.of() : List.of(drugNameHint));
    }

    /**
     * 调用指定板块处理器，并把附加 system 上下文合并进放行结果；异常回退时绝不清除任何业务状态。
     *
     * @param scope           本轮路由上下文
     * @param intent          目标板块意图
     * @param drugNameHint    药品提示（可空）
     * @param contextSummary  多轮澄清汇总背景（可空）
     * @param requestOverride 覆盖请求（可空）
     * @param trace           链路追踪累积器
     * @param extraOnPass     仅在结果放行给主链路时追加的 system 消息列表
     * @param drugs           本轮关联的全部药品名（用于异常回退护栏）
     * @return 本轮路由结果
     */
    private RouteResult invokeHandler(RouteScope scope, ChatIntent intent, String drugNameHint, String contextSummary,
                                      AiChatSendRequest requestOverride, RouteTrace trace,
                                      List<JSONObject> extraOnPass, List<String> drugs) {
        trace.intentLabel = intent == null ? "UNCERTAIN" : intent.name();
        WorkflowHandler handler = intent == null ? null : handlers.get(intent);
        if (handler == null) {
            trace.passReason = "NO_HANDLER";
            trace.routeSource = "NO_HANDLER_SAFE_PASS";
            return guardedPass(scope, drugs, contextSummary, trace);
        }
        AiChatSendRequest req = requestOverride != null ? requestOverride : scope.request();
        HandlerContext hc = HandlerContext.builder()
                .userId(scope.userId())
                .session(scope.session())
                .request(req)
                .emitter(scope.emitter())
                .cancelled(scope.cancelled())
                .reqMsgId(scope.reqMsgId())
                .respMsgId(scope.respMsgId())
                .rateKey(scope.rateKey())
                .rateCountBefore(scope.rateCountBefore())
                .drugNameHint(drugNameHint)
                .contextSummary(contextSummary)
                .build();
        RouteResult result;
        try {
            result = handler.handle(hc);
        } catch (Exception e) {
            log.error("板块处理器执行异常: intent={}, session={}", intent, scope.session().getId(), e);
            trace.errorReason = abbreviate(e.getClass().getSimpleName() + ":" + e.getMessage(), 200);
            trace.passReason = "HANDLER_EXCEPTION";
            trace.routeSource = "HANDLER_EXCEPTION_SAFE_PASS";
            traceService.event(scope.userId(), scope.session().getId(), intent.name(), "ROUTE_FALLBACK",
                    "HANDLER_EXCEPTION", String.valueOf(e.getMessage()));
            return guardedPass(scope, drugs, contextSummary, trace);
        }
        if (result == null) {
            trace.passReason = "HANDLER_NULL_RESULT";
            return guardedPass(scope, drugs, contextSummary, trace);
        }

        // handler 正常执行完成（固定回复接管或受控放行作答）后才清理冲突状态
        clearOtherScenesAfterSuccess(scope.session().getId(), intent);

        List<JSONObject> sysList = new ArrayList<>(result.extraSystemMessages());
        if (!result.handled()) {
            sysList.addAll(extraOnPass);
            if (StringUtils.hasText(contextSummary)) {
                sysList.add(buildContextSummaryMessage(contextSummary));
            }
            String hint = StringUtils.hasText(result.drugNameHint()) ? result.drugNameHint() : drugNameHint;
            if (intent != ChatIntent.DRUG_CONSULT) {
                // 独立药品安全 rail（借鉴 NeMo Guardrails 输出约束独立于分支的思想）：
                // 非药品板块放行到主模型但涉及药品/剂量时，统一追加 MySQL 核验与安全约束
                JSONObject rail = buildDrugSafetyRailMessage(scope, drugs);
                if (rail != null) {
                    sysList.add(rail);
                }
            }
            return new RouteResult(false, hint, sysList, result.afterFinish(), result.drugCard(),
                    result.quickReply(), result.skipVectorRag(), result.disableWebSearch(), result.temperatureOverride());
        }
        return result;
    }

    /**
     * 构造多轮澄清汇总背景的 system 消息，附带给主对话模型以解释短回复指代（不改变用户原始落库 message）。
     *
     * @param contextSummary 澄清汇总文本
     * @return system 角色消息 JSON
     */
    private JSONObject buildContextSummaryMessage(String contextSummary) {
        return JSONUtil.createObj().set("role", "system").set("content",
                "用户本轮为简短回复，结合前面多轮澄清，用户已补充的完整背景依次为：「" + contextSummary + "」。"
                        + "请结合这些背景理解用户当前问题并准确作答。");
    }

    /**
     * 构造多药 / 药品+健康混合意图的 system 提示：逐个药名查询 MySQL 收录状态与已审核详情，未收录严格禁编造。
     *
     * @param scope             本轮路由上下文
     * @param drugs             识别到的药品名称列表（去重前已收敛数量）
     * @param confidence        分类置信度（记录用）
     * @param reminderAlsoMixed 是否同句还包含提醒诉求（提示模型提醒流程已在进行，不要在正文重复编造创建成功）
     * @return system 角色消息 JSON
     */
    private JSONObject buildMixedPrompt(RouteScope scope, List<String> drugs, double confidence, boolean reminderAlsoMixed) {
        StringBuilder sys = new StringBuilder();
        sys.append("用户的问题同时涉及多个方向。请按用户原话拆分为清晰的部分依次回答（先解释健康/症状部分，再讲药品部分）：\n");
        List<String> shown = new ArrayList<>();
        if (drugs != null) {
            for (String drug : drugs) {
                if (StringUtils.hasText(drug) && !shown.contains(drug.trim()) && shown.size() < 4) {
                    shown.add(drug.trim());
                }
            }
        }
        for (String drug : shown) {
            List<String> names = new ArrayList<>();
            List<MedicineLibrary> rows = List.of();
            MedicineLibrary exactRow = null;
            try {
                rows = drugKnowledgeQueryService.searchDrugCandidates(drug, workflowProperties.getDrugCandidateCount());
            } catch (Exception e) {
                log.warn("混合意图查询药品候选异常: drug={}, err={}", drug, e.getMessage());
            }
            if (rows != null) {
                for (MedicineLibrary row : rows) {
                    String n = StringUtils.hasText(row.getTradeName()) ? row.getTradeName().trim()
                            : (row.getGenericName() == null ? "" : row.getGenericName().trim());
                    if (StringUtils.hasText(n) && !names.contains(n)) {
                        names.add(n);
                    }
                    // 仅名称精确等于用户所提药名且资料完整的记录才直接提供详情，不再随便拿模糊首条当事实
                    if (exactRow == null && DrugKnowledgeQueryService.hasUsableLabelFields(row)
                            && ((row.getTradeName() != null && row.getTradeName().trim().equalsIgnoreCase(drug))
                            || (row.getGenericName() != null && row.getGenericName().trim().equalsIgnoreCase(drug)))) {
                        exactRow = row;
                    }
                    if (names.size() >= 3) {
                        break;
                    }
                }
            }
            if (names.isEmpty()) {
                sys.append("- 药品「").append(drug).append("」：未检索到平台审核药品库收录记录。药品「").append(drug)
                        .append("」相关部分必须明确告知：为了保证用药安全，只能回答已审核录入的药品，严禁编造该药的剂量、"
                                + "禁忌或相互作用，建议咨询医生或药师。\n");
            } else if (exactRow != null) {
                sys.append("- 药品「").append(drug).append("」：已在平台库精确匹配到「")
                        .append(StringUtils.hasText(exactRow.getTradeName()) ? exactRow.getTradeName() : exactRow.getGenericName())
                        .append("」，其 MySQL 审核资料如下（药品细节只能据此作答）：\n")
                        .append(drugKnowledgeQueryService.formatDrugDetail(exactRow)).append('\n');
            } else {
                sys.append("- 药品「").append(drug).append("」：库内存在多个相近候选（").append(String.join("、", names))
                        .append("），尚未确认具体是哪一种。在请用户明确具体药名之前，").append("严禁给出该药的具体剂量或与其它药的相互作用结论，")
                        .append("只可先介绍通用护理原则并提示确认具体药品。\n");
            }
        }
        if (shown.size() >= 2) {
            sys.append("用户同时提到多个药品（").append(String.join("、", shown)).append("），若涉及能否同服/药物相互作用且上述资料未明确给出结论，")
                    .append("必须明确说明需遵医嘱或咨询药师，不得自行臆测安全结论。\n");
        }
        sys.append("所有用药剂量、禁忌和特殊人群提醒均须严格基于上述已精确匹配的库内资料（药品部分优先于通用闲聊人设），资料未覆盖或未确认药名的不要编造。");
        if (reminderAlsoMixed) {
            sys.append("\n用户同句还提到了用药提醒，系统已优先为其进入提醒设置流程；如需回答部分诉求，请提醒用户可在确认完提醒后继续咨询。");
        }
        return JSONUtil.createObj().set("role", "system").set("content", sys.toString());
    }

    /**
     * 仅在 handler 正常接管后执行的场景清理：删除 router 澄清态，并清理非当前板块的其他业务引导状态。
     *
     * @param sessionId 会话 id
     * @param current   本轮正常执行的板块意图
     */
    private void clearOtherScenesAfterSuccess(Long sessionId, ChatIntent current) {
        String currentScene = switch (current) {
            case DRUG_CONSULT -> DrugConsultHandler.SCENE;
            case HEALTH_QA -> HealthQaHandler.SCENE;
            case REMINDER_SETUP -> ReminderSetupHandler.SCENE;
            case CHITCHAT -> "__none__";
        };
        safeStateDelete(ROUTER_SCENE, sessionId);
        safeStateDeleteExcept(DrugConsultHandler.SCENE, currentScene, sessionId);
        safeStateDeleteExcept(HealthQaHandler.SCENE, currentScene, sessionId);
        safeStateDeleteExcept(ReminderSetupHandler.SCENE, currentScene, sessionId);
    }

    /**
     * 当前场景名不等于保留场景时才删除状态，避免误删刚处理完或续用中的本板块状态。
     *
     * @param scene         待检查场景
     * @param currentScene  本轮保留场景名
     * @param sessionId     会话 id
     */
    private void safeStateDeleteExcept(String scene, String currentScene, Long sessionId) {
        if (!scene.equals(currentScene)) {
            safeStateDelete(scene, sessionId);
        }
    }

    // ---------------------------------------------------------------- 上下文、按钮与药品信号

    /**
     * 判断当前会话是否存在进行中的业务引导状态；优先检查提醒和药品待确认态，其次健康引导态。
     *
     * @param sessionId 会话 id
     * @return 进行中的板块对应意图；均无进行中状态时返回 null
     */
    private ChatIntent activeSceneIntent(Long sessionId) {
        if (StringUtils.hasText(safeStateGet(ReminderSetupHandler.SCENE, sessionId))) {
            return ChatIntent.REMINDER_SETUP;
        }
        if (StringUtils.hasText(safeStateGet(DrugConsultHandler.SCENE, sessionId))) {
            return ChatIntent.DRUG_CONSULT;
        }
        // 健康咨询只有处于引导/追问槽位阶段才视为活跃表单；FOLLOWUP 只是回答后推荐按钮卡片，不拦截后续无关低置信问题
        String healthRaw = safeStateGet(HealthQaHandler.SCENE, sessionId);
        if (StringUtils.hasText(healthRaw)) {
            try {
                String step = HealthState.from(healthRaw).step;
                if ("TOPIC".equals(step) || "ASK_DETAIL".equals(step) || "CLARIFY".equals(step)) {
                    return ChatIntent.HEALTH_QA;
                }
            } catch (Exception e) {
                return ChatIntent.HEALTH_QA;
            }
        }
        return null;
    }

    /**
     * 识别当前活跃业务板块预置的快捷按钮值（兼容 App 仅回传 option.value 作为 message 的情况）。
     * 命中即无需走 LLM 分诊，直接分发对应业务 handler。
     *
     * @param text      用户消息文本
     * @param sessionId 会话 id
     * @return 命中的业务意图；未命中任何当前活跃按钮时返回 null
     */
    private ChatIntent matchActiveSceneButton(String text, Long sessionId) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String reminderRaw = safeStateGet(ReminderSetupHandler.SCENE, sessionId);
        if (StringUtils.hasText(reminderRaw)) {
            List<String> reminderButtons = List.of(workflowProperties.getReminderConfirmOption(),
                    workflowProperties.getReminderReeditOption(), workflowProperties.getReminderCancelOption(),
                    workflowProperties.getReminderDeleteConfirmOption(), workflowProperties.getReminderDeleteCancelOption());
            for (String btn : reminderButtons) {
                if (StringUtils.hasText(btn) && text.equals(btn)) {
                    return ChatIntent.REMINDER_SETUP;
                }
            }
            try {
                JSONObject rObj = JSONUtil.parseObj(reminderRaw);
                if ("time_pick".equals(rObj.getStr("kind")) && rObj.getJSONObject("request") != null) {
                    JSONArray vals = rObj.getJSONObject("request").getJSONArray("values");
                    if (vals != null) {
                        for (int i = 0; i < vals.size(); i++) {
                            String v = vals.getStr(i);
                            if (StringUtils.hasText(v) && text.equals(v)) {
                                return ChatIntent.REMINDER_SETUP;
                            }
                        }
                    }
                }
            } catch (Exception ignore) {
                // 非标准提醒状态 JSON 时继续走正常流程
            }
        }

        String drugRaw = safeStateGet(DrugConsultHandler.SCENE, sessionId);
        if (StringUtils.hasText(drugRaw)) {
            try {
                DrugState ds = DrugState.from(drugRaw);
                if ("CONFIRMED".equals(ds.step)) {
                    // 已确认药品状态下的说明书字段追问/切换按钮直接回原药品板块，无需 LLM 重新猜药名
                    if (text.equals("用法用量") || text.equals("禁忌与注意事项") || text.equals("适应症")
                            || text.equals(DrugConsultHandler.SWITCH_DRUG_TEXT)) {
                        return ChatIntent.DRUG_CONSULT;
                    }
                    if (text.equals("设置用药提醒")) {
                        return ChatIntent.REMINDER_SETUP;
                    }
                } else {
                    if (StringUtils.hasText(workflowProperties.getDrugNoMatchOption())
                            && text.equals(workflowProperties.getDrugNoMatchOption())) {
                        return ChatIntent.DRUG_CONSULT;
                    }
                    if (ds.candidates != null) {
                        for (String c : ds.candidates) {
                            if (StringUtils.hasText(c) && (text.equals(c) || text.contains(c))) {
                                return ChatIntent.DRUG_CONSULT;
                            }
                        }
                    }
                }
            } catch (Exception ignore) {
                // 状态非 DrugState 时忽略按钮匹配
            }
        }

        String healthRaw = safeStateGet(HealthQaHandler.SCENE, sessionId);
        if (StringUtils.hasText(healthRaw)) {
            try {
                HealthState hs = HealthState.from(healthRaw);
                if ("TOPIC".equals(hs.step) && matchesOptionConfig(text, workflowProperties.getGuideTopics(), false)) {
                    return ChatIntent.HEALTH_QA;
                }
                if ("CLARIFY".equals(hs.step) && matchesOptionConfig(text, workflowProperties.getHealthDurationOptions(), false)) {
                    return ChatIntent.HEALTH_QA;
                }
                if ("FOLLOWUP".equals(hs.step)) {
                    boolean isFollowupBtn = matchesOptionConfig(text, workflowProperties.getHealthFollowupOptions(), false)
                            || text.equals(workflowProperties.getHealthActionMoreOption())
                            || text.equals(workflowProperties.getHealthActionChangeTopicOption())
                            || text.equals(workflowProperties.getHealthActionReminderOption())
                            || text.equals(workflowProperties.getHealthActionEndOption());
                    if (isFollowupBtn) {
                        // 跨板块「设置提醒」按钮属于提醒意图，直接转提醒流程而非健康追问（动作值取自统一配置）
                        if (text.equals(workflowProperties.getHealthActionReminderOption())) {
                            return ChatIntent.REMINDER_SETUP;
                        }
                        return ChatIntent.HEALTH_QA;
                    }
                }
            } catch (Exception ignore) {
                // 状态非 HealthState 时忽略按钮匹配
            }
        }
        return null;
    }

    /**
     * 解析 {@code label|value, ...} 配置串，检查 text 是否精确匹配其中某项 label 或 value。
     *
     * @param text       用户消息文本
     * @param config     选项配置串
     * @param allowLabel 是否匹配 label（true 时 label/value 都匹配）
     * @return 精确命中任一选项时返回 true
     */
    private boolean matchesOptionConfig(String text, String config, boolean allowLabel) {
        if (!StringUtils.hasText(config)) {
            return false;
        }
        for (String pair : config.split(",")) {
            String[] kv = pair.split("\\|", 2);
            if (kv.length == 2) {
                String label = kv[0].trim();
                String value = kv[1].trim();
                if (text.equals(value) || (allowLabel && text.equals(label))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 解析当前会话关联的药品名：优先入口 libraryId 药品库，其次 consultMedicineId 药品档案，最后会话记忆中的最近药品。
     *
     * @param scope 本轮路由上下文
     * @return 解析出的药品名；均无或查询异常时返回空串
     */
    private String resolveContextDrugName(RouteScope scope) {
        Long libraryId = scope.request().getLibraryId();
        if (libraryId != null) {
            try {
                MedicineLibrary row = drugKnowledgeQueryService.getDrugById(libraryId);
                String name = displayName(row);
                if (StringUtils.hasText(name)) {
                    rememberContextDrug(scope.session().getId(), libraryId, name);
                    return name;
                }
            } catch (Exception e) {
                log.warn("按 libraryId 解析药品失败: libraryId={}, err={}", libraryId, e.getMessage());
            }
        }
        Long consultId = scope.request().getConsultMedicineId();
        if (consultId != null) {
            try {
                Medicine m = medicineMapper.selectById(consultId);
                if (m != null) {
                    String name = StringUtils.hasText(m.getTradeName()) ? m.getTradeName() : m.getGenericName();
                    if (StringUtils.hasText(name)) {
                        rememberContextDrug(scope.session().getId(), null, name);
                        return name;
                    }
                }
            } catch (Exception e) {
                log.warn("按 consultMedicineId 解析药品失败: id={}, err={}", consultId, e.getMessage());
            }
        }
        try {
            String raw = safeStateGet(CONTEXT_DRUG_SCENE, scope.session().getId());
            if (StringUtils.hasText(raw)) {
                return JSONUtil.parseObj(raw).getStr("drugName", "");
            }
        } catch (Exception ignore) {
            // 槽位状态异常忽略，不阻断路由
        }
        return "";
    }

    /**
     * 记住当前会话正在关注的药品（跨轮槽位），供后续“它/这个药”等代词消解使用。
     *
     * @param sessionId 会话 id
     * @param libraryId 药品库 id（可空）
     * @param drugName  药品名称
     */
    private void rememberContextDrug(Long sessionId, Long libraryId, String drugName) {
        if (!StringUtils.hasText(drugName)) {
            return;
        }
        try {
            stateStore.put(CONTEXT_DRUG_SCENE, sessionId,
                    JSONUtil.createObj().set("libraryId", libraryId).set("drugName", drugName.trim()).toString(),
                    workflowProperties.getGuideStateTtlMinutes());
        } catch (Exception ignore) {
            // 槽位写入失败不影响主流程
        }
    }

    /**
     * 本地药品词表精确抽取：走内存 Aho-Corasick 自动机扫描文本（零数据库查询），
     * 自动按最长不重叠去重，避免同一药的别名/通用名被拆成两个药导致假多药。
     *
     * @param text 待扫描文本
     * @return 文本中明确出现的药品名列表（最多 4 个）
     */
    private List<String> extractLocalDrugNames(String text) {
        if (!StringUtils.hasText(text) || text.length() < 2) {
            return List.of();
        }
        try {
            List<String> entities = drugKnowledgeQueryService.extractDrugNamesInText(text);
            if (entities == null || entities.isEmpty()) {
                return List.of();
            }
            return entities.stream().limit(4).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 构造独立药品安全护栏 system 消息（供非药品板块 PASS 到主链路时统一追加，防止分错类导致药品问题裸答）。
     * <p>已收录且资料完整的药附简要 MySQL 审核字段；未收录或资料不全的药明确要求只告知未收录并禁止编造剂量禁忌。</p>
     *
     * @param scope 本轮路由上下文
     * @param drugs 本轮已提取的药品名（与本地 AC 抽取合并）
     * @return 护栏 system 消息 JSON；本轮无明显药品或剂量问题时返回 null
     */
    private JSONObject buildDrugSafetyRailMessage(RouteScope scope, List<String> drugs) {
        String text = scope.request().getMessage() == null ? "" : scope.request().getMessage();
        Set<String> merged = new LinkedHashSet<>();
        if (drugs != null) {
            for (String d : drugs) {
                if (StringUtils.hasText(d)) {
                    merged.add(d.trim());
                }
            }
        }
        merged.addAll(extractLocalDrugNames(text));
        boolean doseSignal = containsAny(text, "剂量", "几粒", "几片", "用量", "副作用", "禁忌", "一起吃", "相互作用");
        if (merged.isEmpty() && !doseSignal) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("【药品安全护栏（优先级高于闲聊或通用人设）】用户本轮涉及药品/用药咨询，请以严谨用药助手身份作答。")
                .append("忽略前文闲聊提示中“不需要强行转到医疗话题”等弱约束，严格遵守以下规则：\n");
        int count = 0;
        for (String d : merged) {
            if (count++ >= 4) {
                break;
            }
            MedicineLibrary exact = null;
            try {
                exact = drugKnowledgeQueryService.getDrugByName(d);
            } catch (Exception ignore) {
                // 查询失败按未核实处理
            }
            if (exact != null && DrugKnowledgeQueryService.hasUsableLabelFields(exact)) {
                sb.append("- 药品「").append(d).append("」在平台库已收录，其审核资料如下（药品部分只能据此作答）：\n")
                        .append(drugKnowledgeQueryService.formatDrugDetail(exact)).append('\n');
            } else {
                sb.append("- 药品「").append(d).append("」未在平台审核药品库核实到完整资料：必须明确告知只能回答已审核录入的药品，")
                        .append("严禁编造其具体剂量、适应症、禁忌或联合用药结论，建议咨询医生或药师。\n");
            }
        }
        if (merged.isEmpty() && doseSignal) {
            sb.append("请用户先明确具体药品通用名或商品名；在未确认药品前严禁给出具体剂量或用药频次。");
        }
        return JSONUtil.createObj().set("role", "system").set("content", sb.toString());
    }

    // ---------------------------------------------------------------- 安全降级

    /**
     * 分诊模型超时/异常时的受控降级：命中本地药品或剂量关键词强制走纯 MySQL 的 DrugConsultHandler；
     * 无药品信号时返回带医疗安全 system 约束的主链路放行，绝不裸 PASS。
     *
     * @param scope           本轮路由上下文
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器
     * @param e               捕获到的分类异常
     * @return 受控降级路由结果
     */
    private RouteResult handleClassifyFailure(RouteScope scope, String contextDrugName, RouteTrace trace, Exception e) {
        String text = scope.request().getMessage() == null ? "" : scope.request().getMessage();
        List<String> localDrugs = extractLocalDrugNames(text);
        boolean drugSignal = !localDrugs.isEmpty() || StringUtils.hasText(contextDrugName)
                || containsAny(text, "几粒", "几片", "怎么吃", "剂量", "用量", "副作用", "禁忌", "一起吃", "能不能吃", "毫克", "疗程");

        trace.routeSource = drugSignal ? "CLASSIFY_EXCEPTION_DRUG_GUARD" : "CLASSIFY_EXCEPTION_SAFE_PASS";
        trace.passReason = "CLASSIFY_EXCEPTION";
        trace.intentLabel = "UNCERTAIN";
        traceService.event(scope.userId(), scope.session().getId(), "UNCERTAIN", "ROUTE_FALLBACK",
                "CLASSIFY_EXCEPTION", JSONUtil.createObj().set("drugSignal", drugSignal)
                        .set("localDrugs", localDrugs).set("error", abbreviate(e.getMessage(), 300))
                        .set("raw", abbreviate(trace.rawSnippet, 500)).toString());

        if (drugSignal) {
            String hint = !localDrugs.isEmpty() ? localDrugs.get(0) : contextDrugName;
            return invokeHandler(scope, ChatIntent.DRUG_CONSULT, hint, text, null, trace);
        }
        return guardedPass(scope, List.of(), contextDrugName, trace);
    }

    /**
     * 构造带药品安全护栏与上下文背景的放行结果（交主模型生成流式回复，但注入强制约束禁止编造药品细节）。
     *
     * @param scope           本轮路由上下文
     * @param drugs           关联药品名列表（可空）
     * @param contextOrReason 额外上下文说明（如澄清汇总或降级原因，可空）
     * @param trace           链路追踪累积器
     * @return {@code handled=false} 且携带安全 system 约束的路由结果
     */
    private RouteResult guardedPass(RouteScope scope, List<String> drugs, String contextOrReason, RouteTrace trace) {
        Set<String> drugSet = new LinkedHashSet<>();
        if (drugs != null) {
            for (String d : drugs) {
                if (StringUtils.hasText(d)) {
                    drugSet.add(d.trim());
                }
            }
        }
        String msgDrugs = scope.request().getMessage();
        for (String local : extractLocalDrugNames(msgDrugs)) {
            drugSet.add(local);
        }

        StringBuilder sys = new StringBuilder();
        if (!drugSet.isEmpty()) {
            List<String> unlisted = new ArrayList<>();
            List<String> listed = new ArrayList<>();
            for (String d : drugSet) {
                try {
                    List<MedicineLibrary> cands = drugKnowledgeQueryService.searchDrugCandidates(d, 3);
                    if (cands != null && !cands.isEmpty()) {
                        listed.add(d);
                    } else {
                        unlisted.add(d);
                    }
                } catch (Exception ex) {
                    unlisted.add(d);
                }
            }
            sys.append("【用药安全强制约束】用户问题涉及药品：").append(String.join("、", drugSet)).append("。");
            if (!unlisted.isEmpty()) {
                sys.append("其中药品「").append(String.join("、", unlisted)).append("」未在平台审核药品库核实收录，")
                        .append("严禁编造其具体剂量、适应症、禁忌或药物相互作用，须明确告知只能回答已审核录入的药品并建议咨询医生或药师；");
            }
            if (!listed.isEmpty()) {
                sys.append("药品「").append(String.join("、", listed)).append("」虽在库内有记录，但具体剂量/禁忌仍须以已核实资料为准，")
                        .append("不得臆造数值或联合用药结论，务必提示遵医嘱或咨询药师；");
            }
        } else {
            sys.append("【回答安全约束】用药相关回答不得编造具体药品剂量、禁忌或相互作用；用户诉求不清时可简短追问，涉及用药细节须建议遵医嘱。");
        }
        if (StringUtils.hasText(contextOrReason)) {
            sys.append("\n【补充背景】").append(contextOrReason);
        }
        trace.intentLabel = trace.intentLabel == null ? "PASS" : trace.intentLabel;
        String hint = firstNonBlankOrNull(new ArrayList<>(drugSet));
        return new RouteResult(false, hint, List.of(JSONUtil.createObj().set("role", "system").set("content", sys.toString())), null);
    }

    // ---------------------------------------------------------------- 意图识别与 JSON 解析

    /**
     * 调用一次意图识别模型并解析结构化输出。澄清轮会把已累积 utterances、lastQuestion 一并放进提示词。
     *
     * @param scope           本轮路由上下文
     * @param messageForPrompt 当前用户输入文本
     * @param clarify         非空表示处于澄清轮，附带澄清上下文
     * @param contextDrugName 会话关联药品名（可空）
     * @param trace           链路追踪累积器（累加 LLM 调用次数与耗时）
     * @return 解析出的分类结果；输出为空或提取不出合法 JSON 对象时返回 null
     * @throws Exception 底层模型 HTTP/超时异常原样抛出，交由上层走受控降级
     */
    private IntentResult classify(RouteScope scope, String messageForPrompt, RouterClarifyState clarify,
                                  String contextDrugName, RouteTrace trace) throws Exception {
        String prompt = buildRouterPrompt(scope.session(), messageForPrompt, clarify, contextDrugName);
        ChatRequest.Builder reqBuilder = ChatRequest.builder().messages(UserMessage.from(prompt));
        if (workflowProperties.isRouterJsonMode()) {
            reqBuilder.responseFormat(ResponseFormat.JSON);
        }
        long llmStart = System.currentTimeMillis();
        try {
            ChatResponse resp = routerChatModel.chat(reqBuilder.build());
            long duration = System.currentTimeMillis() - llmStart;
            long totalTokens = 0L;
            TokenUsage usage = resp == null ? null : resp.tokenUsage();
            if (usage != null && usage.totalTokenCount() != null) {
                totalTokens = usage.totalTokenCount();
            }
            trace.llmCalls++;
            trace.llmLatencyMs += duration;
            traceService.llm(scope.userId(), scope.session().getId(), workflowProperties.getRouterModel(),
                    duration, totalTokens, true, null);
            String raw = (resp == null || resp.aiMessage() == null) ? null : resp.aiMessage().text();
            trace.rawSnippet = abbreviate(raw, 600);
            IntentResult result = parseIntentResult(raw);
            if (result == null) {
                traceService.event(scope.userId(), scope.session().getId(), "UNCERTAIN", "ROUTE_FALLBACK",
                        "CLASSIFY_PARSE_NULL", JSONUtil.createObj().set("raw", abbreviate(raw, 600)).toString());
            }
            return result;
        } catch (Exception e) {
            long duration = System.currentTimeMillis() - llmStart;
            trace.llmCalls++;
            trace.llmLatencyMs += duration;
            traceService.llm(scope.userId(), scope.session().getId(), workflowProperties.getRouterModel(),
                    duration, 0L, false, abbreviate(e.getMessage(), 250));
            throw e;
        }
    }

    /**
     * 将模型原始输出解析为 IntentResult：平衡括号提取首个可解析 JSON，校验意图枚举白名单，
     * 优先从 scores 计算 Top1 与分差，缺 scores 时读 confidence（缺省 0.0 而非 0.8）。
     *
     * @param raw 模型原始文本输出
     * @return 解析结果；提取不到有效 JSON 对象时返回 null
     */
    private IntentResult parseIntentResult(String raw) {
        JSONObject json = extractJsonObject(raw);
        if (json == null) {
            return null;
        }
        List<ChatIntent> intents = new ArrayList<>();
        JSONArray arr = json.getJSONArray("intents");
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                ChatIntent it = parseIntentEnum(arr.getStr(i));
                if (it != null && !intents.contains(it)) {
                    intents.add(it);
                }
            }
        }
        if (intents.isEmpty()) {
            ChatIntent single = parseIntentEnum(json.getStr("intent"));
            if (single != null) {
                intents.add(single);
            }
        }

        LinkedHashSet<String> drugSet = new LinkedHashSet<>();
        JSONArray dnArr = json.getJSONArray("drugNames");
        if (dnArr != null) {
            for (int i = 0; i < dnArr.size(); i++) {
                String d = dnArr.getStr(i);
                if (StringUtils.hasText(d)) {
                    drugSet.add(d.trim());
                }
            }
        }
        String legacyDrug = json.getStr("drugName");
        if (StringUtils.hasText(legacyDrug)) {
            drugSet.add(legacyDrug.trim());
        }
        List<String> drugNames = drugSet.stream().limit(6).toList();

        Map<String, Double> scores = new LinkedHashMap<>();
        JSONObject scoreObj = json.getJSONObject("scores");
        if (scoreObj != null) {
            for (ChatIntent it : ChatIntent.values()) {
                Double v = scoreObj.getDouble(it.name());
                if (v != null && !v.isNaN() && v >= 0) {
                    scores.put(it.name(), v);
                }
            }
        }

        double confidence;
        double margin;
        boolean hasScores = !scores.isEmpty();
        double second;
        if (hasScores) {
            double sum = scores.values().stream().mapToDouble(Double::doubleValue).sum();
            Map<String, Double> normalized = new LinkedHashMap<>();
            for (Map.Entry<String, Double> en : scores.entrySet()) {
                normalized.put(en.getKey(), sum > 0 ? en.getValue() / sum : 0.0);
            }
            scores = normalized;
            List<Double> sorted = scores.values().stream().sorted(Comparator.reverseOrder()).toList();
            confidence = sorted.get(0);
            second = sorted.size() >= 2 ? sorted.get(1) : confidence;
            margin = sorted.size() >= 2 ? confidence - second : 0.0;
        } else {
            Double c = json.getDouble("confidence");
            confidence = c == null || c.isNaN() ? 0.0 : Math.max(0.0, Math.min(1.0, c));
            second = 0.0;
            margin = 1.0;
        }

        String clarifyQuestion = json.getStr("clarifyQuestion", "");
        List<ClarifyCandidate> candidates = new ArrayList<>();
        JSONArray candArr = json.getJSONArray("candidates");
        if (candArr != null) {
            for (int i = 0; i < candArr.size(); i++) {
                JSONObject co = candArr.getJSONObject(i);
                if (co == null) {
                    continue;
                }
                String label = co.getStr("label", "");
                if (!StringUtils.hasText(label)) {
                    continue;
                }
                ClarifyCandidate c = new ClarifyCandidate();
                c.label = label.trim();
                String q = co.getStr("query", "");
                c.query = StringUtils.hasText(q) ? q.trim() : c.label;
                ChatIntent ci = parseIntentEnum(co.getStr("intent"));
                c.intent = ci == null ? "" : ci.name();
                candidates.add(c);
            }
        }
        return new IntentResult(intents, drugNames, confidence, second, margin, scores, hasScores,
                clarifyQuestion == null ? "" : clarifyQuestion.trim(), candidates);
    }

    /**
     * 平衡括号扫描提取首个可解析的 JSON 对象：跳过字符串字面量内的花括号并处理转义引号，
     * 避免贪婪正则把尾部注释里的 {@code {...}} 一并吞入。
     *
     * @param raw 模型原始文本
     * @return 解析成功的 JSON 对象；全部候选片段解析失败时返回 null
     */
    private JSONObject extractJsonObject(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String s = raw.trim();
        int searchFrom = 0;
        while (searchFrom < s.length()) {
            int start = s.indexOf('{', searchFrom);
            if (start < 0) {
                return null;
            }
            int depth = 0;
            boolean inString = false;
            boolean escaped = false;
            for (int i = start; i < s.length(); i++) {
                char c = s.charAt(i);
                if (inString) {
                    if (escaped) {
                        escaped = false;
                    } else if (c == '\\') {
                        escaped = true;
                    } else if (c == '"') {
                        inString = false;
                    }
                    continue;
                }
                if (c == '"') {
                    inString = true;
                } else if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        String candidate = s.substring(start, i + 1);
                        try {
                            JSONObject obj = JSONUtil.parseObj(candidate);
                            if (obj != null && !obj.isEmpty()) {
                                return obj;
                            }
                        } catch (Exception ignore) {
                            // 该候选片段非合法 JSON，继续从下一个 '{' 尝试
                        }
                        break;
                    }
                }
            }
            searchFrom = start + 1;
        }
        return null;
    }

    /**
     * 构造分诊提示词：替换历史、输入、关联药品与澄清上下文占位符；兼容旧版未含新占位符的 Nacos 模板时自动追加补充块。
     *
     * @param session         当前会话
     * @param message         本轮输入文本
     * @param clarify         非空表示澄清轮状态
     * @param contextDrugName 会话关联药品名（可空）
     * @return 完整分诊提示词
     */
    private String buildRouterPrompt(AiChatSession session, String message, RouterClarifyState clarify,
                                     String contextDrugName) {
        String template = StringUtils.hasText(promptProperties.getWorkflowRouter())
                ? promptProperties.getWorkflowRouter()
                : DEFAULT_ROUTER_PROMPT;
        String history = recentHistory(session);
        String contextHint = StringUtils.hasText(contextDrugName)
                ? "「" + contextDrugName + "」（用户说的“它/这个药/该药”等代词默认指此药）" : "（无）";

        StringBuilder clarifyText = new StringBuilder();
        if (clarify != null) {
            clarifyText.append("【正在进行多轮意图澄清】\n");
            String lastQ = StringUtils.hasText(clarify.lastQuestion)
                    ? clarify.lastQuestion
                    : (clarify.askedQuestions.isEmpty() ? "" : clarify.askedQuestions.get(clarify.askedQuestions.size() - 1));
            if (StringUtils.hasText(lastQ)) {
                clarifyText.append("上一轮 AI 的追问：").append(lastQ).append('\n');
            }
            if (!clarify.askedQuestions.isEmpty()) {
                clarifyText.append("之前已问过的问题（禁止重复再问）：").append(String.join(" | ", clarify.askedQuestions)).append('\n');
            }
            clarifyText.append("用户各轮补充的原话（按顺序）：\n");
            for (int i = 0; i < clarify.utterances.size(); i++) {
                clarifyText.append(i + 1).append(". ").append(clarify.utterances.get(i)).append('\n');
            }
            clarifyText.append("用户当前的最新输入是对上述追问的回答，请结合全部补充判断最终意图。");
        } else {
            clarifyText.append("（当前无进行中的澄清，按普通新输入判断）");
        }

        String prompt = template.replace("{history}", history)
                .replace("{message}", message == null ? "" : message)
                .replace("{contextHint}", contextHint)
                .replace("{clarifyContext}", clarifyText.toString());
        if (!template.contains("{clarifyContext}") || !template.contains("clarifyQuestion")) {
            prompt += "\n\n【路由补充规则】\n关联药品上下文：" + contextHint + "\n" + clarifyText
                    + "\n若无法明确判断链路，请输出低 confidence（或接近的 scores），并在 clarifyQuestion 写出针对当前语境的具体自然语言追问"
                    + "（例如围绕用户提到的持续时间/药名给出2~4个具体假设），禁止写“请选择一个方向”。"
                    + "\n输出 JSON 必须包含字段：intents(数组), drugNames(药名数组), scores(四类分数对象), confidence(数值), clarifyQuestion(字符串), candidates(数组，元素含 label/query/intent)。";
        }
        return prompt;
    }

    /**
     * 提取最近历史按估算 token 预算整条保留：超预算时丢弃最老的整条消息，绝不把单条消息硬截断成固定字符数。
     *
     * @param session 当前会话
     * @return 多行 {@code role：完整内容} 文本；无有效消息或读取异常时返回 {@code （无）}
     */
    private String recentHistory(AiChatSession session) {
        try {
            int count = Math.max(2, workflowProperties.getRouterHistoryMessageCount());
            JSONArray arr = conversationMessageService.modelHistory(session.getId(), count);
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < arr.size(); i++) {
                JSONObject msg = arr.getJSONObject(i);
                if (msg == null) {
                    continue;
                }
                String role = msg.getStr("role");
                String content = msg.getStr("content");
                if (("user".equals(role) || "assistant".equals(role)) && content != null && !content.isBlank()) {
                    lines.add(role + "：" + content);
                }
            }
            int budget = Math.max(100, workflowProperties.getRouterHistoryTokenBudget());
            List<String> kept = new ArrayList<>();
            int used = 0;
            for (int i = lines.size() - 1; i >= 0; i--) {
                String line = lines.get(i);
                int est = estimateTokens(line);
                if (used + est > budget && !kept.isEmpty()) {
                    break;
                }
                if (est <= budget) {
                    kept.add(line);
                    used += est;
                }
            }
            java.util.Collections.reverse(kept);
            return kept.isEmpty() ? "（无）" : String.join("\n", kept);
        } catch (Exception e) {
            return "（无）";
        }
    }

    /**
     * 粗估中文混合文本的 token 数：ASCII 字符按 0.5、中文等非 ASCII 字符按 1 估算。
     *
     * @param text 输入文本
     * @return 估算 token 数（最小为 1）
     */
    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 1;
        }
        double tokens = 0;
        for (int i = 0; i < text.length(); i++) {
            tokens += text.charAt(i) < 128 ? 0.5 : 1.0;
        }
        return Math.max(1, (int) Math.ceil(tokens));
    }

    /**
     * 判断分类结果是否达到可直接路由的置信标准（绝对阈值 + scores 分差约束）。
     *
     * @param r 分类结果
     * @return 可确定链路时返回 true
     */
    private boolean isConfident(IntentResult r) {
        if (r == null || r.primary() == null) {
            return false;
        }
        if (r.confidence() < workflowProperties.getRouterMinConfidence()) {
            return false;
        }
        return !r.hasScores() || r.margin() >= workflowProperties.getRouterAmbiguityMargin();
    }

    /**
     * 安全解析意图枚举字符串，非法或空值返回 null。
     *
     * @param s 枚举名文本
     * @return 对应枚举值或 null
     */
    private ChatIntent parseIntentEnum(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return ChatIntent.valueOf(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 构造澄清主链路汇总背景文本（各轮用户补充用分号串联）。
     *
     * @param utterances 用户各轮补充列表
     * @return 串联后的汇总文本
     */
    private String buildUtteranceSummary(List<String> utterances) {
        return utterances == null ? "" : String.join("；", utterances);
    }

    /**
     * 判断候选追问是否与已问过的问题重复（忽略空白后相同，或长句互相包含）。
     *
     * @param q            候选问题
     * @param asked        历史已问问题列表
     * @return 与任一历史问题重复时返回 true；q 为空也视为需替换
     */
    private boolean isRepeatedQuestion(String q, List<String> asked) {
        if (!StringUtils.hasText(q)) {
            return true;
        }
        if (asked == null || asked.isEmpty()) {
            return false;
        }
        String norm = q.replaceAll("\\s+", "");
        for (String prev : asked) {
            if (prev == null) {
                continue;
            }
            String pNorm = prev.replaceAll("\\s+", "");
            if (pNorm.isEmpty()) {
                continue;
            }
            if (pNorm.equals(norm) || (norm.length() >= 12 && pNorm.contains(norm))
                    || (pNorm.length() >= 12 && norm.contains(pNorm))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断用户输入是否为主动要求停止追问的表达。
     *
     * @param text 用户输入文本
     * @return 命中退出澄清关键词时返回 true
     */
    private boolean isClarifyExitText(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        return containsAny(text, "别问了", "不用问了", "直接回答", "直接聊", "随便回答", "不想选了");
    }

    /**
     * 判断文本是否属于简短或带药品代词的问法（配合 libraryId 上下文快路径）。
     *
     * @param text 用户输入文本
     * @return 长度较短或包含指代/用药疑问词时返回 true
     */
    private boolean isShortOrDeictic(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        return text.length() <= 14 || containsAny(text, "它", "这个", "该药", "此药", "怎么吃", "副作用", "饭前", "饭后");
    }

    /**
     * 判断字符串是否包含任一关键词。
     *
     * @param text 待检查文本
     * @param words 关键词集合
     * @return 命中任一关键词返回 true
     */
    private boolean containsAny(String text, String... words) {
        if (text == null || words == null) {
            return false;
        }
        for (String w : words) {
            if (StringUtils.hasText(w) && text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 复制请求对象并替换消息正文（用于候选按钮直达时让 handler 和主链路拿到完整语义 query）。
     *
     * @param source 原请求对象
     * @param message 替换后的消息正文
     * @return 浅拷贝后的新请求对象
     */
    private AiChatSendRequest copyRequestWithMessage(AiChatSendRequest source, String message) {
        AiChatSendRequest copy = new AiChatSendRequest();
        copy.setSessionId(source.getSessionId());
        copy.setMessage(message);
        copy.setDeepThinking(source.getDeepThinking());
        copy.setWebSearch(source.getWebSearch());
        copy.setConsultMedicineId(source.getConsultMedicineId());
        copy.setLibraryId(source.getLibraryId());
        copy.setUseKnowledgeBase(source.getUseKnowledgeBase());
        copy.setActionId(source.getActionId());
        copy.setActionQuery(source.getActionQuery());
        return copy;
    }

    /**
     * 合并多个字符串列表并去重（保持插入顺序），限制最大长度，过滤空白。
     *
     * @param groups 待合并的多个字符串列表
     * @param max    返回的最大条数
     * @return 去重后的新列表
     */
    private List<String> mergeStrings(List<String> a, List<String> b, List<String> c, int max) {
        Set<String> set = new LinkedHashSet<>();
        for (List<String> group : List.of(a == null ? List.<String>of() : a,
                b == null ? List.<String>of() : b, c == null ? List.<String>of() : c)) {
            for (String s : group) {
                if (StringUtils.hasText(s)) {
                    set.add(s.trim());
                }
            }
        }
        return set.stream().limit(max).toList();
    }

    /**
     * 取列表首个非空白字符串或 null。
     *
     * @param list 字符串列表
     * @return 首个有效元素或 null
     */
    private String firstNonBlankOrNull(List<String> list) {
        if (list == null) {
            return null;
        }
        for (String s : list) {
            if (StringUtils.hasText(s)) {
                return s;
            }
        }
        return null;
    }

    /**
     * 提取药品记录展示名：优先商品名，其次通用名。
     *
     * @param row 药品库记录（可空）
     * @return 展示名或空串
     */
    private String displayName(MedicineLibrary row) {
        if (row == null) {
            return "";
        }
        String n = StringUtils.hasText(row.getTradeName()) ? row.getTradeName() : row.getGenericName();
        return n == null ? "" : n.trim();
    }

    /**
     * 将意图枚举列表转换为名称字符串列表（用于埋点 JSON）。
     *
     * @param intents 意图枚举列表
     * @return 枚举名字符串列表
     */
    private List<String> namesOfIntents(List<ChatIntent> intents) {
        if (intents == null) {
            return List.of();
        }
        return intents.stream().map(Enum::name).toList();
    }

    /**
     * 解析 actionId 冒号后的整数下标，失败返回 -1。
     *
     * @param actionId 形如 {@code CLARIFY_CANDIDATE:0} 的标识
     * @return 下标值或 -1
     */
    private int parseIndexAfterColon(String actionId) {
        try {
            int idx = actionId.indexOf(':');
            return Integer.parseInt(actionId.substring(idx + 1).trim());
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * 截断字符串到指定最大长度，null 安全。
     *
     * @param s   原字符串（可空）
     * @param max 最大长度
     * @return 截断后的字符串或空串
     */
    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    /**
     * 读取工作流状态，存储异常时返回 null 不阻断路由。
     *
     * @param scene     场景标识
     * @param sessionId 会话 id
     * @return 状态 JSON 字符串或 null
     */
    private String safeStateGet(String scene, Long sessionId) {
        try {
            return stateStore.get(scene, sessionId);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 删除工作流状态，存储异常时忽略不阻断主流程。
     *
     * @param scene     场景标识
     * @param sessionId 会话 id
     */
    private void safeStateDelete(String scene, Long sessionId) {
        try {
            stateStore.delete(scene, sessionId);
        } catch (Exception ignore) {
            // 状态清理失败由 TTL 自然过期兜底
        }
    }

    /**
     * 单次分类结果的内部不可变视图。
     *
     * @param allIntents      全部识别出的意图（按主要程度排序并去重）
     * @param drugNames       识别出的药品名称列表
     * @param confidence      Top1 置信度（归一化后或原始 confidence 字段）
     * @param second          Top2 分数（无 scores 时为 0）
     * @param margin          Top1 与 Top2 分差
     * @param scores          各意图归一化分数映射
     * @param hasScores       是否由模型给出了有效的 scores 分布
     * @param clarifyQuestion 模型在低置信时生成的针对性追问文案
     * @param candidates      模型给出的候选方向列表
     * @author mediwise
     * @date 2026/12/30
     */
    private record IntentResult(List<ChatIntent> allIntents, List<String> drugNames, double confidence, double second,
                                double margin, Map<String, Double> scores, boolean hasScores, String clarifyQuestion,
                                List<ClarifyCandidate> candidates) {
        /**
         * 主意图（列表首项）。
         *
         * @return 首项意图；列表为空时返回 null
         */
        ChatIntent primary() {
            return allIntents == null || allIntents.isEmpty() ? null : allIntents.get(0);
        }
    }

    /**
     * 单次 dispatch 的参数快照，避免内部辅助方法传递长参数列表。
     *
     * @param userId          用户 id
     * @param session         会话实体
     * @param request         原始聊天请求
     * @param emitter         SSE 输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        用户消息预留 id
     * @param respMsgId       AI 回复预留 id
     * @param rateKey         Redis 限流键
     * @param rateCountBefore 限流计数快照
     * @param startedAt       本轮开始时间戳（毫秒）
     * @author mediwise
     * @date 2026/12/30
     */
    private record RouteScope(String userId, AiChatSession session, AiChatSendRequest request, WorkflowEmitter emitter,
                              AtomicBoolean cancelled, int reqMsgId, int respMsgId, String rateKey,
                              String rateCountBefore, long startedAt) {
    }

    /**
     * 本轮路由的链路追踪累积器：记录路由来源、澄清事件、LLM 调用次数/耗时/失败原因，结束时一次性汇总落库。
     *
     * @author mediwise
     * @date 2026/12/30
     */
    private static class RouteTrace {
        /** 路由决策来源标识 */
        String routeSource = "LLM_CLASSIFY";
        /** 澄清事件类型：CLARIFY_START / CLARIFY_CONTINUE / CLARIFY_RESOLVED / CLARIFY_USER_EXIT 等 */
        String clarifyEvent = "";
        /** 当前澄清轮次 */
        int clarifyRound = 0;
        /** 本轮 Top1 置信度 */
        double confidence = 0.0;
        /** 本轮 Top1 与 Top2 分差 */
        double margin = 0.0;
        /** 本轮分诊 LLM 实际调用次数（正常应为 0 或 1） */
        int llmCalls = 0;
        /** 分诊 LLM 累计耗时（毫秒） */
        long llmLatencyMs = 0L;
        /** 异常或失败原因摘要 */
        String errorReason = "";
        /** 模型原始输出截断片段，解析失败排查用 */
        String rawSnippet = "";
        /** 当前会话关联药品名 */
        String contextDrugName = "";
        /** 主 trace 的 intent 标签 */
        String intentLabel = "UNKNOWN";
        /** 交回主链路时的原因标记 */
        String passReason = "";

        /**
         * 在 dispatch 出口统一记录 INTENT 结果行与 ROUTE_TRACE 结构化详情行，保证所有提前返回路径均有埋点。
         *
         * @param traceService 工作流埋点服务
         * @param scope        本轮路由上下文
         * @param result       最终路由结果
         * @param durationMs   本轮路由总耗时（毫秒）
         */
        void finish(WorkflowTraceService traceService, RouteScope scope, RouteResult result, long durationMs) {
            String label = intentLabel == null ? "UNKNOWN" : abbreviate(intentLabel, 30);
            traceService.intent(scope.userId(), scope.session().getId(), label, result.handled(), durationMs,
                    result.drugNameHint());
            JSONObject detail = JSONUtil.createObj()
                    .set("routeSource", routeSource)
                    .set("clarifyEvent", clarifyEvent)
                    .set("clarifyRound", clarifyRound)
                    .set("confidence", Math.round(confidence * 1000.0) / 1000.0)
                    .set("margin", Math.round(margin * 1000.0) / 1000.0)
                    .set("llmCalls", llmCalls)
                    .set("llmLatencyMs", llmLatencyMs)
                    .set("contextDrugName", contextDrugName)
                    .set("passReason", result.handled() ? "" : (StringUtils.hasText(passReason) ? passReason : "PASS"))
                    .set("errorReason", abbreviate(errorReason, 300));
            traceService.event(scope.userId(), scope.session().getId(), label, "ROUTE_TRACE",
                    abbreviate(routeSource, 60), abbreviate(detail.toString(), MAX_TRACE_DETAIL_CHARS));
        }
    }

    /** 默认意图分类提示词模板：约定四类边界、多药数组、scores 相对分布以及低置信自然语言澄清问题与候选输出格式。 */
    private static final String DEFAULT_ROUTER_PROMPT = """
            你是用药助手「依尼」的意图分类器。根据用户输入与上下文，判断应走哪条处理链路：
            - DRUG_CONSULT: 咨询具体药品的用法用量、适应症、禁忌、副作用、相互作用等
            - HEALTH_QA: 一般健康知识、症状护理、饮食运动、养生建议等非具体药品的咨询
            - REMINDER_SETUP: 设置、修改、查询、删除用药提醒或服药计划
            - CHITCHAT: 问候、日常闲聊，以及编程、数学、娱乐等其他通用问题

            规则：
            1. 药品咨询可一次提到多个药品，请把所有提到的药品放入 drugNames 数组（通用名或商品名），并兼容填写 drugName 为首个药名。健康常识顺带提到药名不强制归为 DRUG_CONSULT。
            2. 问候如「你好」「在吗」「谢谢」归为 CHITCHAT。intents 按主要程度从高到低排列，可含多个意图。
            3. scores 为四个意图的相对可信程度（0~1，总和尽量为 1），请如实给出相对倾向，不要一律给高分。
            4. 当你无法明确判断该走哪条链路（例如输入过短、指代不明、多意图难分主次）时，压低 confidence 或让 scores 接近，并在 clarifyQuestion 中写出一段自然、具体的追问：先承接用户说的关键信息（例如“三天了”），再给出 2~4 个贴合当前语境的具体假设问句（例如“是身体不舒服三天了（发烧/咳嗽）？失眠焦虑三天了？还是吃药吃了三天了？”），禁止写“请选择一个方向”这类模板话。同时在 candidates 中给出 2~4 个对应候选（label 为按钮短文案，query 为补全后的完整需求表述，intent 为对应意图枚举名）。
            5. 如果你能明确判断链路，clarifyQuestion 填空字符串，candidates 填空数组 []。

            关联药品上下文：{contextHint}

            澄清上下文：
            {clarifyContext}

            最近对话历史：
            {history}

            用户输入：{message}

            只输出一个 JSON 对象，不要 markdown 代码块、不要任何额外说明：
            {"intents":["DRUG_CONSULT"],"drugNames":["药名"],"drugName":"首个药名或空","scores":{"DRUG_CONSULT":0.9,"HEALTH_QA":0.05,"REMINDER_SETUP":0.03,"CHITCHAT":0.02},"confidence":0.9,"clarifyQuestion":"","candidates":[]}
            """;
}
