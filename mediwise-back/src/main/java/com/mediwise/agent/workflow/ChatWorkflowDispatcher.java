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
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.common.constant.AppConstants;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 工作流分发器：意图识别模型先归类用户提问，再路由到独立的板块处理器。
 *
 * @author mediwise
 * @date 2026/12/17
 */
@Slf4j
@Component
public class ChatWorkflowDispatcher {

    /** 提示词配置，提供可配置的路由分类提示词模板。 */
    private final AgentPromptProperties promptProperties;

    /** 工作流状态存储，用于保存路由兜底待选择状态及各板块引导状态。 */
    private final WorkflowStateStore stateStore;

    /** 工作流埋点服务，记录意图路由耗时、置信度与兜底事件。 */
    private final WorkflowTraceService traceService;

    /** 会话消息服务，用于读取路由分类所需的最近对话历史。 */
    private final ConversationMessageService conversationMessageService;

    /** 工作流参数配置（置信度阈值、兜底文案、候选数、状态 TTL 等）。 */
    private final WorkflowProperties workflowProperties;

    /** 板块处理器公共支撑，提供固定回复下发与快捷选项负载构建能力。 */
    private final com.mediwise.agent.workflow.handler.WorkflowHandlerSupport support;

    /** 药品知识查询服务，混合意图下优先从 MySQL 检索已审核药品候选。 */
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;

    /** 意图识别专用聊天模型（Bean 名 workflowRouterChatModel）。 */
    @Qualifier("workflowRouterChatModel")
    private final OpenAiChatModel routerChatModel;

    /** 按意图枚举索引的板块处理器表，由 Spring 注入的全部 WorkflowHandler 构建。 */
    private final Map<ChatIntent, WorkflowHandler> handlers = new EnumMap<>(ChatIntent.class);

    /**
     * 构造工作流分发器，并将处理器列表按 {@link WorkflowHandler#intent()} 注册到 EnumMap。
     *
     * @param promptProperties          提示词配置
     * @param stateStore                工作流状态存储
     * @param traceService              工作流埋点服务
     * @param conversationMessageService 会话消息服务
     * @param workflowProperties        工作流参数配置
     * @param support                   板块处理器公共支撑组件
     * @param drugKnowledgeQueryService 药品知识查询服务
     * @param routerChatModel           意图路由专用 OpenAI 聊天模型
     * @param handlerList               容器内全部板块处理器实现
     */
    public ChatWorkflowDispatcher(AgentPromptProperties promptProperties,
                                  WorkflowStateStore stateStore,
                                  WorkflowTraceService traceService,
                                  ConversationMessageService conversationMessageService,
                                  WorkflowProperties workflowProperties,
                                  com.mediwise.agent.workflow.handler.WorkflowHandlerSupport support,
                                  DrugKnowledgeQueryService drugKnowledgeQueryService,
                                  @Qualifier("workflowRouterChatModel") OpenAiChatModel routerChatModel,
                                  List<WorkflowHandler> handlerList) {
        this.promptProperties = promptProperties;
        this.stateStore = stateStore;
        this.traceService = traceService;
        this.conversationMessageService = conversationMessageService;
        this.workflowProperties = workflowProperties;
        this.support = support;
        this.drugKnowledgeQueryService = drugKnowledgeQueryService;
        this.routerChatModel = routerChatModel;
        for (WorkflowHandler handler : handlerList) {
            handlers.put(handler.intent(), handler);
        }
    }

    /**
     * 路由结果：{@code handled=true} 表示板块已完整回复；{@code handled=false}（PASS）时由调用方继续流式问答。
     * {@code skipVectorRag=true} 时主链路不再叠加向量 RAG。
     *
     * @param handled             板块是否已完整处理本轮回复；false 表示交回主对话链路生成流式回复
     * @param drugNameHint        识别出的药品名称提示，供主链路检索药品资料使用，可空
     * @param extraSystemMessages 需追加给主对话模型的额外 system 消息列表，不应为 null（可为空列表）
     * @param afterFinish         主对话流式回复完成后的回调任务，可空
     * @param drugCard            流式回复完成后下发或落库的药品卡片 JSON，可空
     * @param quickReply          流式回复完成后下发的快捷选项 JSON，可空
     * @param skipVectorRag       是否跳过主链路的向量 RAG 检索
     * @author mediwise
     * @date 2026/12/29
     */
    public record RouteResult(boolean handled,
                              String drugNameHint,
                              List<JSONObject> extraSystemMessages,
                              Runnable afterFinish,
                              JSONObject drugCard,
                              JSONObject quickReply,
                              boolean skipVectorRag) {
        /**
         * 创建不跳过向量 RAG 的路由结果。
         *
         * @param handled             板块是否已完整处理本轮回复
         * @param drugNameHint        药品名称提示，可空
         * @param extraSystemMessages 额外 system 消息列表
         * @param afterFinish         流式回复完成后的回调任务，可空
         * @param drugCard            药品卡片 JSON，可空
         * @param quickReply          快捷选项 JSON，可空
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
         * @param drugNameHint        药品名称提示，可空
         * @param extraSystemMessages 额外 system 消息列表
         * @param afterFinish         流式回复完成后的回调任务，可空
         */
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, null, null, false);
        }

        /**
         * 构造交回主对话链路处理的 PASS 结果。
         *
         * @return {@code handled=false} 的标准 PASS 路由结果
         */
        public static RouteResult pass() {
            return new RouteResult(false, null, List.of(), null);
        }
    }

    /**
     * 意图识别模型单次分类结果。
     *
     * @param intent      主意图（intents 列表首项）
     * @param drugName    提取到的药品名称，无法确定时为空字符串
     * @param confidence  分类置信度，取值范围 0~1
     * @param allIntents  全部识别出的意图，按主要程度排序且去重
     * @author mediwise
     * @date 2026/12/29
     */
    private record IntentResult(ChatIntent intent, String drugName, double confidence, List<ChatIntent> allIntents) {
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
                }
            }
        };
    }

    /**
     * 工作流入口：在流式任务线程内同步执行（含意图识别模型的阻塞调用）。
     * <p>依次处理上一轮板块自选兜底、意图分类与低置信度二次分类/原板块回归/让用户自选板块、
     * 药品+健康混合意图，最后派发给对应板块处理器；未命中处理器或分类/处理器异常时返回 PASS 回退主对话链路。</p>
     *
     * @param userId          用户 id，用于限流键、埋点与板块处理器上下文
     * @param session         当前 AI 会话实体
     * @param request         本轮聊天请求（含原始消息、深度思考/联网/知识库开关等）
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
        IntentResult intent;
        long startedAt = System.currentTimeMillis();
        // 0. 路由低置信度兜底：上一轮已让用户自选板块
        RouteResult choiceResult = tryRouterChoice(userId, session, request, emitter, cancelled, reqMsgId, respMsgId, rateCountBefore);
        if (choiceResult != null) {
            return choiceResult;
        }
        try {
            intent = classify(session, request.getMessage());
            if (intent != null && intent.confidence() < workflowProperties.getRouterMinConfidence()) {
                // 低置信度二次分类，取置信度更高的一次
                IntentResult second = classify(session, request.getMessage());
                if (second != null && second.confidence() > intent.confidence()) {
                    intent = second;
                }
                if (intent.confidence() < workflowProperties.getRouterMinConfidence()) {
                    // 当前处于某个板块引导流程中时，低置信度短回复优先回到该板块，避免选择选项被误判
                    ChatIntent active = activeSceneIntent(session.getId());
                    if (active != null) {
                        intent = new IntentResult(active, intent.drugName(), intent.confidence(), List.of(active));
                    } else {
                        return askRouterChoice(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                                rateCountBefore, intent, startedAt);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("意图识别失败，回退直聊流程: {}", e.getMessage());
            return RouteResult.pass();
        }
        if (intent == null || intent.intent() == null) {
            return RouteResult.pass();
        }

        log.info("workflow route: session={}, intent={}, intents={}, confidence={}, drug={}",
                session.getId(), intent.intent(), intent.allIntents(), intent.confidence(), intent.drugName());
        clearOtherScenes(session.getId(), intent.intent());

        // 混合意图：药品咨询 + 健康知识同时出现，合并回答并在上下文中说明库内收录情况
        if (intent.allIntents() != null && intent.allIntents().contains(ChatIntent.DRUG_CONSULT)
                && intent.allIntents().contains(ChatIntent.HEALTH_QA)) {
            RouteResult mixed = handleMixedIntent(userId, session, request, intent, startedAt);
            if (mixed != null) {
                return mixed;
            }
        }

        WorkflowHandler handler = handlers.get(intent.intent());
        if (handler == null) {
            return RouteResult.pass();
        }
        HandlerContext context = HandlerContext.builder()
                .userId(userId)
                .session(session)
                .request(request)
                .emitter(emitter)
                .cancelled(cancelled)
                .reqMsgId(reqMsgId)
                .respMsgId(respMsgId)
                .rateKey(AppConstants.REDIS_RATE_AI_CHAT + userId)
                .rateCountBefore(rateCountBefore)
                .drugNameHint(intent.drugName())
                .build();
        RouteResult result;
        try {
            result = handler.handle(context);
        } catch (Exception e) {
            log.error("板块处理器执行异常: intent={}, session={}", intent.intent(), session.getId(), e);
            result = RouteResult.pass();
        }
        traceService.intent(userId, session.getId(), intent.intent().name(), result.handled(),
                System.currentTimeMillis() - startedAt, intent.drugName());
        if (intent.allIntents() != null) {
            traceService.event(userId, session.getId(), intent.intent().name(), "ROUTER_CONFIDENCE",
                    String.valueOf(intent.confidence()), intent.allIntents().toString());
        }
        return result;
    }

    /**
     * 路由低置信度兜底：下发板块快捷选项让用户点选，并在状态存储中记录原始问题。
     * <p>把原始问题、药品提示与 {@code pending=true} 写入 scene=router 的存储，TTL 取引导状态时长；
     * 用户完成选择后由快捷选项回调清理该状态。本轮固定回复已完整下发，返回 {@code handled=true}。</p>
     *
     * @param userId          用户 id
     * @param session         当前 AI 会话
     * @param request         本轮原始聊天请求
     * @param emitter         工作流输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        本轮用户消息预留 id
     * @param respMsgId       本轮 AI 回复预留 id
     * @param rateCountBefore 进入工作流前的 Redis 限流计数原值
     * @param intent          低置信度的意图识别结果（用于提取 drugName 及埋点记录）
     * @param startedAt       本轮路由开始时间戳（毫秒），当前实现未用于返回耗时
     * @return {@code handled=true} 的路由结果
     */
    private RouteResult askRouterChoice(String userId, AiChatSession session, AiChatSendRequest request,
                                        WorkflowEmitter emitter, AtomicBoolean cancelled,
                                        int reqMsgId, int respMsgId, String rateCountBefore,
                                        IntentResult intent, long startedAt) {
        stateStore.put("router", session.getId(), JSONUtil.createObj()
                .set("pending", true)
                .set("original", request.getMessage())
                .set("drugName", intent.drugName() == null ? "" : intent.drugName())
                .toString(), workflowProperties.getGuideStateTtlMinutes());
        String prompt = workflowProperties.getRouterFallbackPrompt();
        List<com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option> options = List.of(
                new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("药品咨询", "药品咨询"),
                new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("健康知识", "健康知识"),
                new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("用药提醒", "用药提醒"),
                new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("随便聊聊", "随便聊聊"));
        support.sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                prompt, AppConstants.REDIS_RATE_AI_CHAT + userId, rateCountBefore,
                () -> support.sendQuickReply(emitter, cancelled, "请选择一个最接近的方向：", options,
                        () -> stateStore.delete("router", session.getId())),
                support.quickReplyPayload("请选择一个最接近的方向：", options));
        traceService.event(userId, session.getId(), intent.intent().name(), "ROUTER_FALLBACK",
                "LOW_CONFIDENCE", "confidence=" + intent.confidence());
        return new RouteResult(true, null, List.of(), null);
    }

    /**
     * 尝试处理上一轮低置信度留下的「板块自选」待完成状态。
     * <p>命中四个固定板块选项时，清除 router 状态并用保存的原始问题重建请求直接派发给所选板块；
     * 输入无法匹配选项时重新下发快捷选项并返回已处理；无待选择状态时返回 null 让正常分类继续。</p>
     *
     * @param userId          用户 id
     * @param session         当前 AI 会话
     * @param request         本轮聊天请求
     * @param emitter         工作流输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        本轮用户消息预留 id
     * @param respMsgId       本轮 AI 回复预留 id
     * @param rateCountBefore 进入工作流前的 Redis 限流计数原值
     * @return 已接管时的路由结果；无待处理自选状态返回 null，所选板块无处理器时返回 PASS
     */
    private RouteResult tryRouterChoice(String userId, AiChatSession session, AiChatSendRequest request,
                                        WorkflowEmitter emitter, AtomicBoolean cancelled,
                                        int reqMsgId, int respMsgId, String rateCountBefore) {
        String raw = stateStore.get("router", session.getId());
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        JSONObject state = JSONUtil.parseObj(raw);
        if (!Boolean.TRUE.equals(state.getBool("pending"))) {
            return null;
        }
        String text = request.getMessage() == null ? "" : request.getMessage().trim();
        ChatIntent chosen = switch (text) {
            case "药品咨询" -> ChatIntent.DRUG_CONSULT;
            case "健康知识" -> ChatIntent.HEALTH_QA;
            case "用药提醒" -> ChatIntent.REMINDER_SETUP;
            case "随便聊聊" -> ChatIntent.CHITCHAT;
            default -> null;
        };
        if (chosen == null) {
            // 等待板块选择期间收到无法识别的输入（如旧的「其他」选项），继续要求选择而不是误路由
            String prompt = workflowProperties.getRouterFallbackPrompt();
            List<com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option> options = List.of(
                    new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("药品咨询", "药品咨询"),
                    new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("健康知识", "健康知识"),
                    new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("用药提醒", "用药提醒"),
                    new com.mediwise.agent.workflow.handler.WorkflowHandlerSupport.Option("随便聊聊", "随便聊聊"));
            String question = "请选择一个最接近的方向：";
            support.sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                    prompt, AppConstants.REDIS_RATE_AI_CHAT + userId, rateCountBefore,
                    () -> support.sendQuickReply(emitter, cancelled, question, options,
                            () -> stateStore.delete("router", session.getId())),
                    support.quickReplyPayload(question, options));
            return new RouteResult(true, null, List.of(), null);
        }
        stateStore.delete("router", session.getId());
        clearOtherScenes(session.getId(), chosen);
        AiChatSendRequest copied = new AiChatSendRequest();
        copied.setSessionId(request.getSessionId());
        copied.setMessage(state.getStr("original", request.getMessage()));
        copied.setDeepThinking(request.getDeepThinking());
        copied.setWebSearch(request.getWebSearch());
        copied.setConsultMedicineId(request.getConsultMedicineId());
        copied.setLibraryId(request.getLibraryId());
        copied.setUseKnowledgeBase(request.getUseKnowledgeBase());
        WorkflowHandler handler = handlers.get(chosen);
        if (handler == null) {
            return RouteResult.pass();
        }
        HandlerContext context = HandlerContext.builder()
                .userId(userId).session(session).request(copied).emitter(emitter)
                .cancelled(cancelled).reqMsgId(reqMsgId).respMsgId(respMsgId)
                .rateKey(AppConstants.REDIS_RATE_AI_CHAT + userId).rateCountBefore(rateCountBefore)
                .drugNameHint(state.getStr("drugName", "")).build();
        RouteResult result = handler.handle(context);
        traceService.intent(userId, session.getId(), chosen.name(), result.handled(), 0, state.getStr("drugName", ""));
        return result;
    }

    /**
     * 混合意图处理：健康知识 + 药品咨询，注入拆分回答与库内收录情况的 system 提示后交回主链路流式回复。
     * <p>药品候选优先走 MySQL 结构化检索；未收录时在提示词中约束模型如实告知只回答已审核药品，
     * 有候选时列出名称并提醒用户确认具体药品。返回的 {@code handled=false} 以便主对话模型生成合并回复。</p>
     *
     * @param userId    用户 id，用于记录混合意图路由埋点
     * @param session   当前 AI 会话
     * @param request   本轮聊天请求（当前实现未直接读取，保留给路由扩展）
     * @param intent    包含药品名的混合意图识别结果
     * @param startedAt 本轮路由开始时间戳（毫秒），当前实现未直接使用
     * @return 携带额外 system 消息与药品名提示、{@code handled=false} 的路由结果
     */
    private RouteResult handleMixedIntent(String userId, AiChatSession session, AiChatSendRequest request,
                                          IntentResult intent, long startedAt) {
        String drugName = intent.drugName() == null ? "" : intent.drugName();
        StringBuilder sys = new StringBuilder();
        sys.append("用户的问题同时涉及「健康知识」和「药品咨询」两部分。请拆成两部分清晰回答："
                + "先回答健康知识部分（常见原因、日常护理、何时就医）；再回答药品部分。\n");
        if (StringUtils.hasText(drugName)) {
            List<String> names = new ArrayList<>();
            // MySQL 结构化药品候选优先，向量检索仅作可选兜底
            List<MedicineLibrary> mysqlCandidates = drugKnowledgeQueryService.searchDrugCandidates(
                    drugName, workflowProperties.getDrugCandidateCount());
            for (MedicineLibrary row : mysqlCandidates) {
                String n = StringUtils.hasText(row.getTradeName()) ? row.getTradeName() : row.getGenericName();
                if (StringUtils.hasText(n) && !names.contains(n.trim())) {
                    names.add(n.trim());
                }
            }
            if (names.isEmpty()) {
                sys.append("药品「").append(drugName).append("」未收录在系统审核药品库中。"
                        + "药品部分必须明确告知：为了保证用药安全，只能回答已审核录入的药品，建议咨询医生或药师。\n");
            } else {
                sys.append("药品库中可能相关的药品有：").append(String.join("、", names))
                        .append("。请提醒用户先确认具体想了解哪一个药品；本次不要编造这些药品的说明书细节，"
                                + "可基于检索到的资料谨慎说明并提示确认。\n");
            }
        }
        JSONObject system = JSONUtil.createObj().set("role", "system").set("content", sys.toString());
        traceService.event(userId, session.getId(), "MIXED", "ROUTER_CONFIDENCE",
                String.valueOf(intent.confidence()), intent.allIntents().toString());
        return new RouteResult(false, drugName, List.of(system), null);
    }

    /**
     * 判断当前会话是否存在进行中的板块状态，用于低置信度短回复优先回到原板块。
     * <p>按健康知识、药品咨询、用药提醒的顺序检查，命中多个并存状态时返回首个命中的板块。</p>
     *
     * @param sessionId 会话 id
     * @return 进行中的板块对应意图；均无进行中状态时返回 null
     */
    private ChatIntent activeSceneIntent(Long sessionId) {
        if (StringUtils.hasText(stateStore.get(HealthQaHandler.SCENE, sessionId))) {
            return ChatIntent.HEALTH_QA;
        }
        if (StringUtils.hasText(stateStore.get(DrugConsultHandler.SCENE, sessionId))) {
            return ChatIntent.DRUG_CONSULT;
        }
        if (StringUtils.hasText(stateStore.get(ReminderSetupHandler.SCENE, sessionId))) {
            return ChatIntent.REMINDER_SETUP;
        }
        return null;
    }

    /**
     * 清理非当前板块的路由兜底与引导状态，避免跨板块残留状态干扰后续多轮流程。
     *
     * @param sessionId 会话 id
     * @param current   本轮确认或选择的当前意图，对应板块状态保留不删
     */
    private void clearOtherScenes(Long sessionId, ChatIntent current) {
        stateStore.delete("router", sessionId);
        if (current != ChatIntent.DRUG_CONSULT) {
            stateStore.delete(DrugConsultHandler.SCENE, sessionId);
        }
        if (current != ChatIntent.HEALTH_QA) {
            stateStore.delete(HealthQaHandler.SCENE, sessionId);
        }
        if (current != ChatIntent.REMINDER_SETUP) {
            stateStore.delete(ReminderSetupHandler.SCENE, sessionId);
        }
    }

    // ---------------------------------------------------------------- 意图识别

    /**
     * 调用意图识别模型对本轮消息分类，并从模型文本输出中提取首个 JSON 对象解析结果。
     * <p>优先解析 {@code intents} 数组并去重，数组为空或缺失时回退单值 {@code intent} 字段；
     * 无法识别的枚举值忽略，置信度缺省 0.8 并收敛到 0~1。</p>
     *
     * @param session 当前会话，用于拼接最近对话历史
     * @param message 用户本轮输入文本
     * @return 解析出的意图结果；模型输出为空、无 JSON、意图枚举全部无效或单值无法映射时返回 null
     */
    private IntentResult classify(AiChatSession session, String message) {
        String prompt = buildRouterPrompt(session, message);
        String raw = routerChatModel.chat(prompt);
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        Matcher matcher = Pattern.compile("\\{[\\s\\S]*\\}").matcher(raw);
        if (!matcher.find()) {
            return null;
        }
        JSONObject json = JSONUtil.parseObj(matcher.group());
        List<ChatIntent> intents = new ArrayList<>();
        JSONArray arr = json.getJSONArray("intents");
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                try {
                    ChatIntent it = ChatIntent.valueOf(arr.getStr(i));
                    if (!intents.contains(it)) {
                        intents.add(it);
                    }
                } catch (Exception ignore) {
                }
            }
        }
        if (intents.isEmpty()) {
            try {
                intents.add(ChatIntent.valueOf(json.getStr("intent", "")));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        double confidence = json.getDouble("confidence", 0.8);
        confidence = Math.max(0, Math.min(1, confidence));
        String drugName = json.getStr("drugName", "");
        return new IntentResult(intents.get(0), StringUtils.hasText(drugName) ? drugName.trim() : "",
                confidence, intents);
    }

    /**
     * 构建意图路由提示词：优先使用配置的模板，缺省用 {@link #DEFAULT_ROUTER_PROMPT}，替换历史与当前输入占位符。
     *
     * @param session 当前会话，用于提取最近对话历史
     * @param message 用户本轮输入文本
     * @return 替换 {@code {history}} 与 {@code {message}} 占位符后的完整提示词
     */
    private String buildRouterPrompt(AiChatSession session, String message) {
        String template = StringUtils.hasText(promptProperties.getWorkflowRouter())
                ? promptProperties.getWorkflowRouter()
                : DEFAULT_ROUTER_PROMPT;
        return template.replace("{history}", recentHistory(session)).replace("{message}", message);
    }

    /**
     * 提取最近 6 条会话消息压缩为路由提示词上下文，单条内容最多保留 60 字符。
     * <p>只保留 user/assistant 角色；读取异常时降级返回 {@code （无）}，保证历史读取失败不阻断意图分类。</p>
     *
     * @param session 当前会话
     * @return 多行 {@code role：内容} 文本；无有效消息或读取失败时返回 {@code （无）}
     */
    private String recentHistory(AiChatSession session) {
        try {
            JSONArray arr = conversationMessageService.modelHistory(session.getId(), 6);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.size(); i++) {
                JSONObject msg = arr.getJSONObject(i);
                String role = msg.getStr("role");
                String content = msg.getStr("content");
                if ("user".equals(role) || "assistant".equals(role)) {
                    sb.append(role).append("：")
                            .append(content == null ? "" : content.substring(0, Math.min(content.length(), 60)))
                            .append('\n');
                }
            }
            return sb.length() == 0 ? "（无）" : sb.toString();
        } catch (Exception e) {
            return "（无）";
        }
    }

    /** 默认意图分类提示词模板：约定四类意图边界、多意图 intents 数组、drugName、confidence 及 JSON 输出格式。 */
    private static final String DEFAULT_ROUTER_PROMPT = """
            你是用药助手「依尼」的意图分类器。根据用户输入（结合最近对话历史），将其分类为以下四类之一：
            - DRUG_CONSULT: 咨询具体药品的用法用量、适应症、禁忌、副作用、相互作用等
            - HEALTH_QA: 一般健康知识、症状护理、饮食运动、养生建议等非具体药品的咨询
            - REMINDER_SETUP: 设置、修改、查询、删除用药提醒或服药计划
            - CHITCHAT: 问候、日常闲聊，以及编程、数学、娱乐等其他通用问题

            如果是药品咨询，请同时在 drugName 中给出药品通用名或商品名（历史对话中出现过的药品也算）；无法确定时填空字符串。
            健康常识里顺带提到药品不影响归类为 HEALTH_QA。「你好」「在吗」「谢谢」等问候归为 CHITCHAT，不能拒绝回答。

            最近对话历史：
            {history}

            用户输入：{message}

            intents 数组可以包含多个意图（按主要程度从高到低排列），例如「感冒了能不能吃阿莫西林」应输出 ["HEALTH_QA","DRUG_CONSULT"]。
            confidence 为 0~1 的分类置信度，不确定时给低分。
            只输出一个 JSON 对象，不要输出任何其他内容：{"intents":["DRUG_CONSULT/HEALTH_QA/REMINDER_SETUP/CHITCHAT"],"confidence":0.9,"drugName":"药名或空字符串"}
            """;
}
