package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.state.WorkflowState.DrugState;
import com.mediwise.entity.MedicineLibrary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 药品咨询板块（纯 MySQL 结构化轨道）：候选检索与说明读取均只查 MySQL {@code medicine_library}。
 * <p>不依赖也不回退 Qdrant 向量库：查到即基于最新字段生成卡片与回答上下文；查不到直接提示暂未收录。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Component
public class DrugConsultHandler implements WorkflowHandler {

    /** 药品咨询在状态存储中的场景标识 */
    public static final String SCENE = "drug";

    /** MySQL 药品结构化查询服务 */
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;
    /** 工作流状态存储，保存待用户确认的候选药品列表 */
    private final WorkflowStateStore stateStore;
    /** 板块公共输出、卡片组装和持久化能力 */
    private final WorkflowHandlerSupport support;
    /** 药品候选数量、未收录文案和确认选项配置 */
    private final com.mediwise.agent.workflow.WorkflowProperties workflowProperties;
    /** 工作流追踪服务，记录候选召回与确认结果 */
    private final com.mediwise.agent.workflow.WorkflowTraceService traceService;

    /**
     * 构造药品咨询处理器并注入查询、状态、公共支撑、配置和追踪依赖。
     *
     * @param drugKnowledgeQueryService 药品结构化查询服务
     * @param stateStore                工作流状态存储
     * @param support                   处理器公共能力
     * @param workflowProperties        工作流配置
     * @param traceService              工作流追踪服务
     */
    public DrugConsultHandler(DrugKnowledgeQueryService drugKnowledgeQueryService,
                              WorkflowStateStore stateStore,
                              WorkflowHandlerSupport support,
                              com.mediwise.agent.workflow.WorkflowProperties workflowProperties,
                              com.mediwise.agent.workflow.WorkflowTraceService traceService) {
        this.drugKnowledgeQueryService = drugKnowledgeQueryService;
        this.stateStore = stateStore;
        this.support = support;
        this.workflowProperties = workflowProperties;
        this.traceService = traceService;
    }

    /**
     * {@inheritDoc}
     * <p>实现：固定声明药品咨询意图。</p>
     */
    @Override
    public ChatIntent intent() {
        return ChatIntent.DRUG_CONSULT;
    }

    /**
     * {@inheritDoc}
     * <p>实现：优先处理上一轮候选确认状态；未确认时从 MySQL 召回候选并下发二次确认卡片。
     * 用户确认后读取 MySQL 最新药品字段，下发 {@code drug_card} 事件及结构化 system 上下文，
     * 返回 {@code handled=false} 和 {@code skipVectorRag=true} 交主模型严格基于 MySQL 资料作答；未收录或无候选时直接固定回复。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String pendingRaw = stateStore.get(SCENE, context.sessionId());
        if (StringUtils.hasText(pendingRaw)) {
            ChatWorkflowDispatcher.RouteResult confirmed = resolveConfirm(context, pendingRaw);
            if (confirmed != null) {
                return confirmed;
            }
        }

        // 若上一轮候选确认未直接消费本条消息，则按新的药品咨询重新检索
        String drugName = context.drugNameHint() == null ? "" : context.drugNameHint().trim();
        if (!StringUtils.hasText(drugName) && context.request().getLibraryId() != null) {
            // 从药品库卡片进入且未提取到药名时，按 libraryId 直读 MySQL 补全药名提示
            MedicineLibrary byId = drugKnowledgeQueryService.getDrugById(context.request().getLibraryId());
            if (byId != null) {
                drugName = StringUtils.hasText(byId.getTradeName()) ? byId.getTradeName() : byId.getGenericName();
                drugName = drugName == null ? "" : drugName;
            }
        }

        List<String> candidateNames = collectCandidateNames(context.request().getMessage(), drugName);
        traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                "DRUG_CANDIDATES", String.valueOf(candidateNames.size()), drugName);
        if (candidateNames.isEmpty()) {
            String reply;
            if (!StringUtils.hasText(drugName)) {
                // 用户尚未说出具体药品：先引导提供药名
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
        for (String name : candidateNames) {
            options.add(new WorkflowHandlerSupport.Option(name, name));
        }
        String noMatchLabel = workflowProperties.getDrugNoMatchOption();
        options.add(new WorkflowHandlerSupport.Option(noMatchLabel, noMatchLabel));

        // 持久化原始提问（多轮澄清场景优先存汇总背景）与候选列表，供下一轮点选后还原最初问题
        String originalQuery = StringUtils.hasText(context.contextSummary())
                ? context.contextSummary() : context.request().getMessage();
        stateStore.put(SCENE, context.sessionId(), new DrugState(
                        originalQuery,
                        options.subList(0, options.size() - 1).stream().map(WorkflowHandlerSupport.Option::value).toList())
                        .serialize(),
                support.stateTtlMinutes());

        String prompt = candidateNames.size() == 1
                ? "找到 1 个可能相关的药品，请确认是不是你要问的："
                : workflowProperties.getDrugConfirmPrompt();
        String quickQuestion = workflowProperties.getDrugConfirmQuickQuestion();
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), prompt,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), quickQuestion, options,
                        () -> stateStore.delete(SCENE, context.sessionId())),
                support.quickReplyPayload(quickQuestion, options));
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 仅从 MySQL 读取候选药品名称（药品名索引模糊召回 + Mapper 精确/包含回退），不查向量库。
     * 展示名优先取商品名，缺省取通用名；按 LinkedHashSet 去重并受配置候选上限约束。
     *
     * @param message  用户原始消息
     * @param drugName 已提取或补全的药名提示；为空时使用 message 检索
     * @return 非 null 的候选展示名列表；查询异常或无命中时返回空列表或部分结果
     */
    private List<String> collectCandidateNames(String message, String drugName) {
        int limit = Math.max(1, workflowProperties.getDrugCandidateCount());
        Set<String> names = new LinkedHashSet<>();
        try {
            String keyword = StringUtils.hasText(drugName) ? drugName : message;
            List<MedicineLibrary> rows = drugKnowledgeQueryService.searchDrugCandidates(keyword, limit);
            if (rows != null) {
                for (MedicineLibrary row : rows) {
                    String name = StringUtils.hasText(row.getTradeName())
                            ? row.getTradeName().trim()
                            : (row.getGenericName() == null ? "" : row.getGenericName().trim());
                    if (StringUtils.hasText(name)) {
                        names.add(name);
                    }
                    if (names.size() >= limit) {
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("MySQL 药品候选召回失败: {}", e.getMessage());
        }
        return names.stream().limit(limit).toList();
    }

    /**
     * 处理候选确认轮：识别“无匹配”或候选药品；命中后清理待确认状态、读取 MySQL 详情、发送药品卡片并返回主模型放行结果。
     *
     * @param context    请求上下文
     * @param pendingRaw 上一轮的药品确认状态 JSON
     * @return 已处理或放行回答的路由结果；输入为空或不匹配候选时返回 null，交由上层按新咨询继续处理
     */
    private ChatWorkflowDispatcher.RouteResult resolveConfirm(HandlerContext context, String pendingRaw) {
        DrugState pending = DrugState.from(pendingRaw);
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

        // 直读 MySQL 最新完整字段：修改药品库后下一次对话立即生效；未收录直接提示未收录
        MedicineLibrary drug = drugKnowledgeQueryService.getDrugByName(confirmed);
        if (drug == null) {
            String reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", confirmed);
            support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), reply,
                    context.rateKey(), context.rateCountBefore(), null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        JSONObject cardEvent = support.buildDrugCard(drug);
        try {
            // 卡片事件失败不阻断回答，降级为纯文本 + system 上下文继续输出
            context.emitter().sendEvent("drug_card", cardEvent.toString());
        } catch (Exception e) {
            log.warn("drug_card 下发失败，降级为纯文本: {}", e.getMessage());
        }
        String detailText = drugKnowledgeQueryService.formatDrugDetail(drug);
        String sysContent = "用户已确认要咨询的药品是「" + confirmed + "」，其最初的问题是：「" + originalQuery + "」。\n"
                + "以下是平台药品库（MySQL）中该药品的最新结构化说明资料：\n" + detailText + "\n"
                + "回答要求：\n"
                + "1. 严格基于上述药品字段回答用户问题，不得编造资料中未出现的剂量、适应症、禁忌或相互作用；"
                + "资料未覆盖的信息请如实说明，并建议咨询医生或药师。\n"
                + "2. 涉及用药剂量、禁忌、特殊人群或联合用药时，明确提示遵医嘱或严格按说明书使用。\n"
                + "3. 药品资料卡片已在上方展示，正文无需大段重复卡片摘要，重点解答用户最初的问题。";
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content", sysContent);
        // skipVectorRag=true：药品说明咨询只基于 MySQL 字段，主对话链路不再叠加 Qdrant RAG 上下文
        return new ChatWorkflowDispatcher.RouteResult(false, confirmed, List.of(sys), null,
                cardEvent.getJSONObject("card"), null, true);
    }

    /**
     * 将用户回复匹配到候选药名：先按整串相等匹配，再按回复中包含候选药名匹配。
     *
     * @param text       去除首尾空白后的用户回复
     * @param candidates 待确认候选药名列表
     * @return 命中的候选药名；未命中返回 null
     */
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
