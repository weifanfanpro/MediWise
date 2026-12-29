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

    private final AgentPromptProperties promptProperties;
    private final WorkflowStateStore stateStore;
    private final WorkflowTraceService traceService;
    private final ConversationMessageService conversationMessageService;
    private final WorkflowProperties workflowProperties;
    private final com.mediwise.agent.workflow.handler.WorkflowHandlerSupport support;
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;
    @Qualifier("workflowRouterChatModel")
    private final OpenAiChatModel routerChatModel;
    private final Map<ChatIntent, WorkflowHandler> handlers = new EnumMap<>(ChatIntent.class);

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

    /** 路由结果：handled=true 表示板块已完整回复；PASS 时由调用方继续流式问答。skipVectorRag=true 时主链路不再叠加向量 RAG。 */
    public record RouteResult(boolean handled,
                              String drugNameHint,
                              List<JSONObject> extraSystemMessages,
                              Runnable afterFinish,
                              JSONObject drugCard,
                              JSONObject quickReply,
                              boolean skipVectorRag) {
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish,
                           JSONObject drugCard,
                           JSONObject quickReply) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, drugCard, quickReply, false);
        }

        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, null, null, false);
        }

        public static RouteResult pass() {
            return new RouteResult(false, null, List.of(), null);
        }
    }

    private record IntentResult(ChatIntent intent, String drugName, double confidence, List<ChatIntent> allIntents) {
    }

    /** 工作流输出通道：由 SSE 发射器适配。 */
    public interface WorkflowEmitter {
        void sendEvent(String name, String json) throws Exception;

        void sendData(String json) throws Exception;

        void complete();
    }

    public static WorkflowEmitter sseEmitter(SseEmitter emitter, AtomicBoolean cancelled) {
        return new WorkflowEmitter() {
            @Override
            public void sendEvent(String name, String json) throws Exception {
                if (!cancelled.get()) {
                    emitter.send(SseEmitter.event().name(name).data(json));
                }
            }

            @Override
            public void sendData(String json) throws Exception {
                if (!cancelled.get()) {
                    emitter.send(SseEmitter.event().data(json));
                }
            }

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
     * 工作流入口：在流式任务线程内调用（含意图识别阻塞调用）。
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

    /** 路由低置信度兜底：让用户点选板块，下一轮按选择直接派发并还原原始问题。 */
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

    /** 混合意图：健康知识 + 药品咨询，一次回复拆两部分并给出库内药品确认信息。 */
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

    /** 当前是否存在进行中的板块状态（用于低置信度短回复回到原板块）。 */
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

    private String buildRouterPrompt(AiChatSession session, String message) {
        String template = StringUtils.hasText(promptProperties.getWorkflowRouter())
                ? promptProperties.getWorkflowRouter()
                : DEFAULT_ROUTER_PROMPT;
        return template.replace("{history}", recentHistory(session)).replace("{message}", message);
    }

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
