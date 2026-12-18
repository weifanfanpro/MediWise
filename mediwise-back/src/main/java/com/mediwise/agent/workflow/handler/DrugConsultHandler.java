package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.dto.request.AiChatSendRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 药品咨询板块：多候选检索 → 用户确认 → 卡片 + 结合最初问题作答。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Component
public class DrugConsultHandler implements WorkflowHandler {

    public static final String SCENE = "drug";

    private final AgentRagChatService ragChatService;
    private final WorkflowStateStore stateStore;
    private final WorkflowHandlerSupport support;
    private final com.mediwise.agent.workflow.WorkflowProperties workflowProperties;
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;

    public DrugConsultHandler(AgentRagChatService ragChatService,
                              WorkflowStateStore stateStore,
                              WorkflowHandlerSupport support,
                              com.mediwise.agent.workflow.WorkflowProperties workflowProperties,
                              com.mediwise.agent.workflow.WorkflowTraceService traceService) {
        this.ragChatService = ragChatService;
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
    }

    @Override
    public ChatIntent intent() {
        return ChatIntent.DRUG_CONSULT;
    }

    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String pendingRaw = stateStore.get(SCENE, context.sessionId());
        if (StringUtils.hasText(pendingRaw)) {
            ChatWorkflowDispatcher.RouteResult confirmed = resolveConfirm(context, pendingRaw);
            if (confirmed != null) {
                return confirmed;
            }
        }

        String drugName = context.drugNameHint() == null ? "" : context.drugNameHint();
        List<Document> candidates = ragChatService.retrieveDrugCandidates(
                context.request().getMessage(), drugName,
                workflowProperties.getDrugCandidateCount(), workflowProperties.getDrugBroadMatchScore());
        int candidateCount = candidates == null ? 0 : candidates.size();
        traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                "DRUG_CANDIDATES", String.valueOf(candidateCount), drugName);
        if (candidates == null || candidates.isEmpty()) {
            String reply;
            if (!StringUtils.hasText(drugName)) {
                // 用户尚未说出具体药品：不要误报未收录，先引导提供药名
                reply = "请问你想咨询哪一种药品？可以输入药品的通用名或商品名，例如「999复方感冒灵颗粒」「布洛芬缓释胶囊」；也可以直接从药箱里选择药品。";
            } else {
                reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", drugName);
            }
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), reply,
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        for (Document doc : candidates) {
            Map<String, Object> meta = doc.getMetadata() != null ? doc.getMetadata() : Map.of();
            String name = StringUtils.hasText(WorkflowHandlerSupport.str(meta.get("drug_name")))
                    ? WorkflowHandlerSupport.str(meta.get("drug_name"))
                    : WorkflowHandlerSupport.str(meta.get("trade_name"));
            if (StringUtils.hasText(name)) {
                options.add(new WorkflowHandlerSupport.Option(name, name));
            }
        }
        String noMatchLabel = workflowProperties.getDrugNoMatchOption();
        options.add(new WorkflowHandlerSupport.Option(noMatchLabel, noMatchLabel));

        stateStore.put(SCENE, context.sessionId(), new com.mediwise.agent.workflow.state.WorkflowState.DrugState(
                        context.request().getMessage(),
                        options.subList(0, options.size() - 1).stream().map(WorkflowHandlerSupport.Option::value).toList())
                        .serialize(),
                support.stateTtlMinutes());

        String prompt = candidates.size() == 1
                ? "找到 1 个可能相关的药品，请确认是不是你要问的："
                : workflowProperties.getDrugConfirmPrompt();
        String quickQuestion = "点选后我会给出该药品的详细说明；如果都不是，请选择最后一项。";
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), prompt,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), quickQuestion, options,
                        () -> stateStore.delete(SCENE, context.sessionId())),
                support.quickReplyPayload(quickQuestion, options));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    private ChatWorkflowDispatcher.RouteResult resolveConfirm(HandlerContext context, String pendingRaw) {
        com.mediwise.agent.workflow.state.WorkflowState.DrugState pending =
                com.mediwise.agent.workflow.state.WorkflowState.DrugState.from(pendingRaw);
        String originalQuery = pending.query;
        List<String> candidates = pending.candidates == null ? List.of() : pending.candidates;
        String text = context.message();
        if (text.isEmpty()) {
            return null;
        }
        if (text.equals(workflowProperties.getDrugNoMatchOption())) {
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                    "DRUG_CONFIRM", "NO_MATCH", originalQuery);
            stateStore.delete(SCENE, context.sessionId());
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(),
                    "好的，请直接输入你想了解的药品名称（通用名或商品名），我重新帮你查。",
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        String confirmed = matchCandidate(text, candidates);
        if (confirmed == null) {
            stateStore.delete(SCENE, context.sessionId());
            return null;
        }
        traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                "DRUG_CONFIRM", "CONFIRMED", confirmed + " | " + originalQuery);
        stateStore.delete(SCENE, context.sessionId());

        List<Document> hits = ragChatService.retrieveDrug(confirmed);
        if (hits == null || hits.isEmpty()) {
            String reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", confirmed);
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), reply,
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }
        JSONObject cardEvent = support.buildDrugCard(hits.get(0));
        try {
            context.emitter().sendEvent("drug_card", cardEvent.toString());
        } catch (Exception e) {
            log.warn("drug_card 下发失败，降级为纯文本: {}", e.getMessage());
        }
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content",
                "用户已确认要咨询的药品是「" + confirmed + "」，其最初的问题是：「" + originalQuery + "」。"
                        + "药品资料卡片已在上方展示，正文不要重复药品名称、适应症、用法用量摘要、禁忌等卡片已展示的字段；"
                        + "只针对用户最初问题中卡片未覆盖的部分做简洁补充（如漏服处理、特殊人群、相互作用、注意事项提醒等）。"
                        + "如果最初问题本身只是询问卡片已展示的用法用量/禁忌，请只用一两句话做提醒和就医建议，不要再次罗列说明书内容。"
                        + "若资料不足以回答，请如实说明。");
        return new ChatWorkflowDispatcher.RouteResult(false, confirmed, List.of(sys), null,
                cardEvent.getJSONObject("card"), null);
    }

    private String matchCandidate(String text, List<String> candidates) {
        for (String c : candidates) {
            if (text.equals(c)) {
                return c;
            }
        }
        for (String c : candidates) {
            if (text.contains(c)) {
                return c;
            }
        }
        return null;
    }
}
