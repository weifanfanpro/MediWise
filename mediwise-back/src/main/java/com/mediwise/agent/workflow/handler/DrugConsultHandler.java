package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.agent.workflow.WorkflowTraceService;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 药品咨询板块（纯 MySQL 结构化轨道）：精确命中直答 + 候选消歧 + 已确认药品上下文跨轮追问。
 * <p>设计借鉴开源对话管理成熟做法：Rasa Slots 将已确认药品持久化为会话槽位，避免每轮重复确认；
 * Rasa NLG 槽位模板将说明书数值逐字填进模板直出，不经 LLM 改写；Rasa FormAction 校验失败重问机制
 * 保证候选未匹配时不粗暴清空原问题，而是保持表单并给出序号/指代提示。开放比较/联合用药问题才交给
 * 主模型作答，并强制关闭联网搜索覆盖、跳过通用向量 RAG、降低温度并严格绑定 MySQL 字段。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
@Slf4j
@Component
public class DrugConsultHandler implements WorkflowHandler {

    /** 药品咨询在状态存储中的场景标识 */
    public static final String SCENE = "drug";

    /** 已确认态会话内切换药品的按钮文案 */
    public static final String SWITCH_DRUG_TEXT = "换个药品咨询";

    /** 中文序号解析正则：匹配“第一个”“第2个”“第 三 种”“二”“1”等序数表达 */
    private static final Pattern ORDINAL_PATTERN = Pattern.compile(
            "^(?:第\\s*([一二三四五六七八九十1-9])\\s*(?:个|种|项|条)?|([一二三四五六七八九十1-9]))$");

    /** MySQL 药品结构化查询服务 */
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;
    /** 工作流状态存储，保存待确认候选列表或已确认药品槽位 */
    private final WorkflowStateStore stateStore;
    /** 板块公共输出、卡片组装和持久化能力 */
    private final WorkflowHandlerSupport support;
    /** 药品候选数量、未收录文案和确认选项配置 */
    private final WorkflowProperties workflowProperties;
    /** 工作流追踪服务，记录候选召回与确认结果 */
    private final WorkflowTraceService traceService;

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
                              WorkflowProperties workflowProperties,
                              WorkflowTraceService traceService) {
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
     * <p>实现：按三级状态推进：CANDIDATE（候选消歧）→ CONFIRMED（已确认药品上下文，追问直接围绕该药作答）；
     * 商品名精确命中或指定 libraryId 时免确认直接作答；说明书字段类追问走模板逐字直出，其余交主模型低温作答。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        String raw = safeGetState(context.sessionId());
        DrugState state = parseDrugState(raw);

        if (state != null && "CANDIDATE".equals(state.step)) {
            ChatWorkflowDispatcher.RouteResult candidateResult = resolveCandidate(context, state);
            if (candidateResult != null) {
                return candidateResult;
            }
            // 用户在候选阶段输入了明确的新药名/新话题，旧候选已清理，继续走下方新药品检索
        }

        if (state != null && "CONFIRMED".equals(state.step)) {
            String text = context.message();
            if (SWITCH_DRUG_TEXT.equals(text)) {
                safeDeleteState(context.sessionId());
                sendPlainReply(context, "好的，请告诉我你想咨询的新药品名称（通用名或商品名均可）。", null);
                return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
            }
            MedicineLibrary confirmed = findConfirmedDrug(state);
            if (confirmed != null && !shouldSwitchDrug(context, confirmed)) {
                return answerConfirmedDrug(context, confirmed, state.query, context.message());
            }
            if (confirmed == null) {
                // 已确认药品已被后台删除：清理失效槽位，继续按本轮输入重新检索
                safeDeleteState(context.sessionId());
            }
        }

        return handleFreshDrugQuery(context, context.drugNameHint());
    }

    /**
     * 处理新一轮药品检索：入口 libraryId 直达、完整商品名精确命中直答、模糊多候选下发确认卡、无候选给出未收录安全提示。
     *
     * @param context       请求上下文
     * @param drugNameInput 意图识别或补充给出的药名提示
     * @return 本轮路由结果
     */
    private ChatWorkflowDispatcher.RouteResult handleFreshDrugQuery(HandlerContext context, String drugNameInput) {
        String drugName = drugNameInput == null ? "" : drugNameInput.trim();
        MedicineLibrary libraryRow = null;
        if (context.request().getLibraryId() != null) {
            try {
                libraryRow = drugKnowledgeQueryService.getDrugById(context.request().getLibraryId());
            } catch (Exception ignore) {
                // libraryId 查询失败时继续按名称检索
            }
            if (libraryRow != null && !StringUtils.hasText(drugName)) {
                drugName = displayName(libraryRow);
            }
        }

        // 入口指定了明确的药品库记录且本轮不是其他新药品的明确检索，直接围绕该药作答（0 重复确认）
        if (libraryRow != null && (drugName.isEmpty() || !containsDifferentNamedDrug(context, libraryRow))) {
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                    "DRUG_DIRECT_HIT", "LIBRARY_ID", libraryRow.getId() == null ? "" : String.valueOf(libraryRow.getId()));
            return answerConfirmedDrug(context, libraryRow, context.message(), context.message());
        }

        int limit = Math.max(1, workflowProperties.getDrugCandidateCount());
        List<MedicineLibrary> rows = collectCandidateRows(drugName.isEmpty() ? context.request().getMessage() : drugName, limit);
        List<MedicineLibrary> usableRows = rows.stream()
                .filter(DrugKnowledgeQueryService::hasUsableLabelFields).toList();
        List<MedicineLibrary> candidatePool = usableRows.isEmpty() ? rows : usableRows;
        List<String> candidateNames = toDistinctDisplayNames(candidatePool, limit);

        traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                "DRUG_CANDIDATES", String.valueOf(candidateNames.size()), drugName);
        if (candidateNames.isEmpty()) {
            String reply;
            if (!StringUtils.hasText(drugName)) {
                reply = "请问你想咨询哪一种药品？可以输入药品的通用名或商品名，例如「999复方感冒灵颗粒」「布洛芬缓释胶囊」；也可以直接从药箱里选择药品。";
            } else {
                reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", drugName);
            }
            sendPlainReply(context, reply, null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        // 完整商品名精确命中（文本中直接写出完整商品名或 drugName 精确等于商品名）且仅匹配 1 条不同记录：免确认直答
        MedicineLibrary exactTradeRow = findUniqueExactTradeRow(rows, drugName, context.message());
        if (exactTradeRow != null) {
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                    "DRUG_DIRECT_HIT", "EXACT_TRADE_NAME", displayName(exactTradeRow));
            return answerConfirmedDrug(context, exactTradeRow, context.message(), context.message());
        }

        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        for (String name : candidateNames) {
            options.add(new WorkflowHandlerSupport.Option(name, name, "DRUG_CANDIDATE"));
        }
        String noMatchLabel = workflowProperties.getDrugNoMatchOption();
        options.add(new WorkflowHandlerSupport.Option(noMatchLabel, noMatchLabel, "DRUG_NO_MATCH"));

        String originalQuery = StringUtils.hasText(context.contextSummary())
                ? context.contextSummary() : context.request().getMessage();
        stateStore.put(SCENE, context.sessionId(),
                new DrugState(originalQuery, candidateNames).serialize(), support.stateTtlMinutes());

        String prompt = candidateNames.size() == 1
                ? "找到 1 个可能相关的药品，请确认是不是你要问的："
                : workflowProperties.getDrugConfirmPrompt();
        String quickQuestion = workflowProperties.getDrugConfirmQuickQuestion();
        sendCandidateReply(context, prompt, quickQuestion, options);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 候选消歧轮处理：支持药名点选/包含匹配、序号（1/第一个/最后一个）选择、无匹配重选；
     * 未识别的短追问保持候选表单并重新引导（借鉴 Rasa Form 校验重问），明确的新药输入才退出旧候选。
     *
     * @param context    请求上下文
     * @param pending    CANDIDATE 阶段状态
     * @return 已处理结果；明确切换为新药品输入时清理状态并返回 null 交回新检索流程
     */
    private ChatWorkflowDispatcher.RouteResult resolveCandidate(HandlerContext context, DrugState pending) {
        List<String> candidates = pending.candidates == null ? List.of() : pending.candidates;
        String text = context.message();
        if (text.isEmpty()) {
            return null;
        }

        if (text.equals(workflowProperties.getDrugNoMatchOption())) {
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                    "DRUG_CONFIRM", "NO_MATCH", pending.query);
            safeDeleteState(context.sessionId());
            sendPlainReply(context, "好的，请直接输入你想了解的药品名称（通用名或商品名），我重新帮你查。", null);
            return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
        }

        String chosenCandidate = matchCandidate(text, candidates);
        String confirmed = chosenCandidate != null ? chosenCandidate : matchOrdinal(text, candidates);
        if (confirmed != null) {
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                    "DRUG_CONFIRM", "CONFIRMED", confirmed + " | " + pending.query);
            safeDeleteState(context.sessionId());
            MedicineLibrary drug;
            try {
                drug = drugKnowledgeQueryService.getDrugByName(confirmed);
            } catch (Exception e) {
                drug = null;
            }
            if (drug == null) {
                String reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", confirmed);
                sendPlainReply(context, reply, null);
                return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
            }
            // 原问题用于还原最初提问；若本轮用户又补充了疑问则一并带给模型
            String question = StringUtils.hasText(pending.query) ? pending.query : text;
            String currentQuestion = text.equals(confirmed) ? question : (question + "；补充提问：" + text);
            return answerConfirmedDrug(context, drug, currentQuestion, text);
        }

        // 未直接命中候选：若本地词表或药名提示识别出新的非候选药品实体，则按新药品继续检索（保留用户最新语义）
        if (hasOtherNewDrugEntity(context, candidates)) {
            safeDeleteState(context.sessionId());
            return null;
        }

        // 其余情况视为对当前候选的追问或模糊回应：保留 CANDIDATE 状态与原问题，重新列出候选与序号提示，不让用户重来
        List<WorkflowHandlerSupport.Option> options = new ArrayList<>();
        StringBuilder numbered = new StringBuilder();
        for (int i = 0; i < candidates.size(); i++) {
            String c = candidates.get(i);
            options.add(new WorkflowHandlerSupport.Option(c, c, "DRUG_CANDIDATE"));
            numbered.append(i + 1).append(". ").append(c).append("  ");
        }
        String noMatch = workflowProperties.getDrugNoMatchOption();
        options.add(new WorkflowHandlerSupport.Option(noMatch, noMatch, "DRUG_NO_MATCH"));
        numbered.append("\n你可以点击上方药名、回复序号（如「1」「第一个」），或直接输入准确药名。如果都不是，请选择「").append(noMatch).append("」。");

        stateStore.put(SCENE, context.sessionId(),
                new DrugState(pending.query, candidates).serialize(), support.stateTtlMinutes());
        traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT",
                "DRUG_CONFIRM", "REASK", text);
        String question = "请确认具体是哪一个药品：";
        sendCandidateReply(context, numbered.toString(), question, options);
        return new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null);
    }

    /**
     * 围绕已确认的药品生成回答：优先说明书字段模板逐字直出（数值零改写），其余开放问题交主模型低温严格基于 MySQL 作答。
     * <p>会将 CONFIRMED 状态持久化并刷新 TTL，供下一轮连续追问直接复用；资料核心字段全空时直接给安全说明，不调模型编造。</p>
     *
     * @param context       请求上下文
     * @param drug          已确认药品的 MySQL 记录
     * @param originalQuery 最初问题背景（用于还原用户初衷）
     * @param currentQuery  本轮实际问题文本
     * @return 本轮路由结果（模板直答 handled=true；模型作答 handled=false 且 skipVectorRag/disableWebSearch=true）
     */
    private ChatWorkflowDispatcher.RouteResult answerConfirmedDrug(HandlerContext context, MedicineLibrary drug,
                                                                   String originalQuery, String currentQuery) {
        String name = displayName(drug);
        if (!DrugKnowledgeQueryService.hasUsableLabelFields(drug)) {
            safeDeleteState(context.sessionId());
            String incompleteReply = "「" + name + "」已在平台药品库建档，但说明书核心字段（适应症、用法用量等）暂未完善。"
                    + "为保证用药安全，暂不提供具体剂量或禁忌推断，建议咨询医生或药师查看纸质说明书，或换个药品咨询。";
            List<WorkflowHandlerSupport.Option> retryOptions = List.of(
                    new WorkflowHandlerSupport.Option(SWITCH_DRUG_TEXT, SWITCH_DRUG_TEXT, "DRUG_CONSULT"));
            support.sendFixedDrugReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), incompleteReply,
                    null, null, retryOptions, "你可以直接输入其他已收录药品的名称", context.rateKey(), context.rateCountBefore());
            return new ChatWorkflowDispatcher.RouteResult(true, name, List.of(), null);
        }

        stateStore.put(SCENE, context.sessionId(),
                DrugState.confirmed(drug.getId(), name, originalQuery).serialize(), support.stateTtlMinutes());

        JSONObject cardEvent = support.buildDrugCard(drug);
        JSONObject cardBody = cardEvent.getJSONObject("card");

        // 说明书具体字段追问：直接按模板填入 MySQL 原值输出，不经 LLM 改写数字与单位
        String templateAnswer = renderFieldTemplate(currentQuery, drug, name);
        if (templateAnswer != null) {
            List<WorkflowHandlerSupport.Option> followOptions = buildFollowupOptions();
            String followQuestion = "还可以继续了解「" + name + "」的其它方面：";
            support.sendFixedDrugReply(context.userId(), context.session(), context.request(), context.emitter(),
                    context.cancelled(), context.reqMsgId(), context.respMsgId(), templateAnswer,
                    cardBody, cardEvent, followOptions, followQuestion, context.rateKey(), context.rateCountBefore());
            traceService.event(context.userId(), context.sessionId(), "DRUG_CONSULT", "DRUG_TEMPLATE_ANSWER",
                    "VERBATIM", name);
            return new ChatWorkflowDispatcher.RouteResult(true, name, List.of(), null);
        }

        // 开放综合问题：读取 MySQL 详情，补充同句提到的其它药品核验信息，严格约束交主模型生成
        StringBuilder otherInfo = new StringBuilder();
        appendOtherDrugContext(context, drug, otherInfo);

        String detailText = drugKnowledgeQueryService.formatDrugDetail(drug);
        String safeOriginal = StringUtils.hasText(originalQuery) ? originalQuery : currentQuery;
        String sysContent = "用户已确认要咨询的药品是「" + name + "」，其最初的问题是：「" + safeOriginal + "」，"
                + "本轮问题是：「" + currentQuery + "」。\n"
                + "以下是平台药品库（MySQL）中该药品的最新结构化说明资料：\n" + detailText + "\n"
                + otherInfo
                + "回答要求：\n"
                + "1. 药品部分严格基于上述 MySQL 药品字段回答用户本轮问题及最初问题，不得编造资料中未出现的剂量、适应症、禁忌或相互作用；"
                + "资料未覆盖的信息请如实说明未在审核资料中载明，并建议咨询医生或药师。\n"
                + "2. 涉及用药剂量、禁忌、特殊人群（孕妇/儿童/老人/肝肾功能异常）或联合用药时，明确提示遵医嘱或严格按说明书使用。\n"
                + "3. 药品资料卡片已在上方展示，正文重点解答用户问题本身，不必大段重复卡片摘要。";
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content", sysContent);

        try {
            context.emitter().sendEvent("drug_card", cardEvent.toString());
        } catch (Exception e) {
            log.warn("drug_card 下发失败，降级为纯文本: {}", e.getMessage());
        }

        List<WorkflowHandlerSupport.Option> followOptions = buildFollowupOptions();
        String followQuestion = "还可以继续问「" + name + "」：";
        JSONObject quickReply = support.quickReplyPayload(followQuestion, followOptions);
        Runnable afterFinish = () -> support.sendQuickReply(context.emitter(), context.cancelled(),
                followQuestion, followOptions, null);

        // disableWebSearch=true：药品审核轨道禁止外部网页摘要覆盖库内说明书；temperatureOverride=0.2：减少自由发挥
        return new ChatWorkflowDispatcher.RouteResult(false, name, List.of(sys), afterFinish,
                cardBody, quickReply, true, true, 0.2);
    }

    /**
     * 将说明书中的明确字段按模板逐字填充返回：仅在用户问题聚焦单一字段且对应字段非空时触发。
     *
     * @param question 用户本轮问题文本
     * @param drug     药品库记录
     * @param name     药品展示名
     * @return 逐字模板回复文本；属于开放性综合问题或对应字段缺失时返回 null
     */
    private String renderFieldTemplate(String question, MedicineLibrary drug, String name) {
        if (!StringUtils.hasText(question)) {
            return null;
        }
        // 联合用药或对比类复合问题交给模型综合，不做单字段模板直出
        if (containsAny(question, "一起", "同时", "搭配", "相互作用", "区别", "对比", "哪个好", "怀孕", "孕妇", "哺乳", "儿童", "小孩")) {
            return null;
        }
        if (containsAny(question, "禁忌", "注意事项", "副作用", "不良反应", "不能吃", "慎用")) {
            StringBuilder sb = new StringBuilder("「").append(name).append("」的禁忌与注意事项（摘自平台药品库说明书）：\n");
            boolean appended = false;
            if (StringUtils.hasText(drug.getContraindications())) {
                sb.append("【禁忌】").append(drug.getContraindications().trim()).append('\n');
                appended = true;
            }
            if (StringUtils.hasText(drug.getWarnings())) {
                sb.append("【注意事项】").append(drug.getWarnings().trim()).append('\n');
                appended = true;
            }
            if (appended) {
                sb.append("\n以上仅为说明书载明内容，若服药后出现不适请及时就医并遵医嘱处理。");
                return sb.toString();
            }
        }
        if (containsAny(question, "适应症", "治什么", "管什么", "用于什么", "能治")) {
            if (StringUtils.hasText(drug.getIndication())) {
                return "「" + name + "」的适应症（摘自平台药品库说明书）：\n【适应症】"
                        + drug.getIndication().trim() + "\n\n请结合具体症状遵医嘱使用，不建议自行长期或超范围用药。";
            }
        }
        if (containsAny(question, "用法用量", "怎么吃", "怎么服用", "一次吃", "吃几", "剂量", "几粒", "几片", "用量", "多久吃一次")) {
            StringBuilder sb = new StringBuilder("「").append(name).append("」的用法用量（摘自平台药品库说明书）：\n");
            boolean appended = false;
            if (StringUtils.hasText(drug.getDoseText())) {
                sb.append("【单次用量】").append(drug.getDoseText().trim()).append('\n');
                appended = true;
            }
            if (StringUtils.hasText(drug.getDosageSummary())) {
                sb.append("【用法用量】").append(drug.getDosageSummary().trim()).append('\n');
                appended = true;
            }
            if (drug.getDailyFrequency() != null) {
                sb.append("【每日次数】每日 ").append(drug.getDailyFrequency()).append(" 次\n");
                appended = true;
            }
            String mealText = mealTimingLabel(drug.getMealTiming());
            if (StringUtils.hasText(mealText)) {
                sb.append("【餐时建议】").append(mealText).append('\n');
            }
            if (appended) {
                sb.append("\n请严格按说明书剂量或遵医嘱服用，切勿自行加量或减量。");
                return sb.toString();
            }
        }
        return null;
    }

    /**
     * 在已确认药品作答时，若同句还提到其它药品（如“它和阿莫西林能一起吃吗”），检索其 MySQL 收录资料供联合判断参考。
     *
     * @param context 请求上下文
     * @param drug    当前主确认药品
     * @param out     追加内容的 StringBuilder
     */
    private void appendOtherDrugContext(HandlerContext context, MedicineLibrary drug, StringBuilder out) {
        Set<String> others = new LinkedHashSet<>();
        List<String> localEntities = drugKnowledgeQueryService.extractDrugNamesInText(context.message());
        if (localEntities != null) {
            others.addAll(localEntities);
        }
        if (others.isEmpty()) {
            return;
        }
        String mainTrade = drug.getTradeName() == null ? "" : drug.getTradeName().trim();
        String mainGeneric = drug.getGenericName() == null ? "" : drug.getGenericName().trim();
        for (String other : others) {
            if (other.equals(mainTrade) || other.equals(mainGeneric)
                    || (StringUtils.hasText(mainTrade) && mainTrade.contains(other))
                    || (StringUtils.hasText(mainGeneric) && mainGeneric.equals(other))) {
                continue;
            }
            List<MedicineLibrary> candidates;
            try {
                candidates = drugKnowledgeQueryService.searchDrugCandidates(other, 3);
            } catch (Exception e) {
                candidates = List.of();
            }
            List<MedicineLibrary> usable = candidates == null ? List.of()
                    : candidates.stream().filter(DrugKnowledgeQueryService::hasUsableLabelFields).toList();
            if (usable.isEmpty()) {
                out.append("\n补充提到药品「").append(other).append("」：未在平台审核药品库核实到完整说明书资料，")
                        .append("严禁编造该药剂量或与「").append(displayName(drug)).append("」同服的具体结论，须建议咨询医生或药师。");
            } else {
                MedicineLibrary exact = findUniqueExactTradeRow(usable, other, other);
                if (exact != null || (usable.size() == 1 && (other.equals(usable.get(0).getGenericName())
                        || other.equals(usable.get(0).getTradeName())))) {
                    MedicineLibrary row = exact != null ? exact : usable.get(0);
                    out.append("\n补充提到药品「").append(other).append("」的库内资料：\n")
                            .append(drugKnowledgeQueryService.formatDrugDetail(row));
                } else {
                    List<String> names = toDistinctDisplayNames(usable, 3);
                    out.append("\n补充提到药品「").append(other).append("」在库内有多个相近候选：")
                            .append(String.join("、", names))
                            .append("。因未明确具体剂型，请提醒用户补充确认具体药名后再判断同服安全性，切勿自行挑选一个药给相互作用结论。");
                }
            }
        }
    }

    /**
     * 构造已确认药品回答后的固定追问快捷按钮列表（字段类按钮走模板直答，提醒/换药品按钮走对应流程）。
     *
     * @return 快捷选项列表
     */
    private List<WorkflowHandlerSupport.Option> buildFollowupOptions() {
        return List.of(
                new WorkflowHandlerSupport.Option("用法用量", "用法用量", "DRUG_CONSULT"),
                new WorkflowHandlerSupport.Option("禁忌与注意事项", "禁忌与注意事项", "DRUG_CONSULT"),
                new WorkflowHandlerSupport.Option("适应症", "适应症", "DRUG_CONSULT"),
                new WorkflowHandlerSupport.Option("设置用药提醒", "设置用药提醒", "REMINDER_SETUP"),
                new WorkflowHandlerSupport.Option(SWITCH_DRUG_TEXT, SWITCH_DRUG_TEXT, "DRUG_CONSULT"));
    }

    /**
     * 判断已确认药品场景下用户是否明确切换到了另一个新药品主题。
     *
     * @param context   请求上下文
     * @param confirmed 当前已确认药品记录
     * @return 明确在问另一种新药且不含当前药代词指代时返回 true
     */
    private boolean shouldSwitchDrug(HandlerContext context, MedicineLibrary confirmed) {
        String text = context.message();
        if (containsAny(text, "它", "这个", "该药", "此药", "这药")) {
            return false;
        }
        if (context.request().getLibraryId() != null && confirmed.getId() != null
                && !context.request().getLibraryId().equals(confirmed.getId())) {
            return true;
        }
        String trade = confirmed.getTradeName() == null ? "" : confirmed.getTradeName().trim();
        String generic = confirmed.getGenericName() == null ? "" : confirmed.getGenericName().trim();
        boolean mentionsCurrent = (!trade.isEmpty() && text.contains(trade)) || (!generic.isEmpty() && text.contains(generic));
        if (mentionsCurrent) {
            return false;
        }
        String hint = context.drugNameHint() == null ? "" : context.drugNameHint().trim();
        if (!StringUtils.hasText(hint)) {
            return false;
        }
        return !hint.equalsIgnoreCase(trade) && !hint.equalsIgnoreCase(generic)
                && (trade.isEmpty() || !trade.contains(hint)) && (generic.isEmpty() || !generic.contains(hint));
    }

    /**
     * 判断带 libraryId 的上下文请求里是否明确提到了另一个非本药名称（避免入口药品抢占用户新提到的药）。
     *
     * @param context 请求上下文
     * @param row     libraryId 对应的药品记录
     * @return 文本明确包含其它药名实体且不包含本药时返回 true
     */
    private boolean containsDifferentNamedDrug(HandlerContext context, MedicineLibrary row) {
        List<String> entities = drugKnowledgeQueryService.extractDrugNamesInText(context.message());
        if (entities == null || entities.isEmpty()) {
            return false;
        }
        String trade = row.getTradeName() == null ? "" : row.getTradeName().trim();
        String generic = row.getGenericName() == null ? "" : row.getGenericName().trim();
        for (String e : entities) {
            if (!e.equals(trade) && !e.equals(generic) && (trade.isEmpty() || !trade.contains(e))
                    && (generic.isEmpty() || !generic.equals(e))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断候选阶段未识别输入是否包含明确的非候选新药实体。
     *
     * @param context    请求上下文
     * @param candidates 当前候选名列表
     * @return 存在不在候选列表中的新药品实体时返回 true
     */
    private boolean hasOtherNewDrugEntity(HandlerContext context, List<String> candidates) {
        String hint = context.drugNameHint() == null ? "" : context.drugNameHint().trim();
        if (StringUtils.hasText(hint) && context.message().contains(hint)) {
            for (String c : candidates) {
                if (c.equals(hint) || c.contains(hint) || hint.contains(c)) {
                    return false;
                }
            }
            return true;
        }
        List<String> local = drugKnowledgeQueryService.extractDrugNamesInText(context.message());
        if (local == null || local.isEmpty()) {
            return false;
        }
        for (String e : local) {
            boolean inCandidate = false;
            for (String c : candidates) {
                if (c.equals(e) || c.contains(e) || e.contains(c)) {
                    inCandidate = true;
                    break;
                }
            }
            if (!inCandidate) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按名称匹配候选列表：先整串忽略大小写相等，再按去空白包含匹配（按候选长度降序避免短名吞掉长名）。
     *
     * @param text       用户回复文本
     * @param candidates 候选名称列表
     * @return 命中的候选名；未命中返回 null
     */
    private String matchCandidate(String text, List<String> candidates) {
        for (String c : candidates) {
            if (c != null && text.equalsIgnoreCase(c.trim())) {
                return c;
            }
        }
        List<String> byLengthDesc = new ArrayList<>(candidates);
        byLengthDesc.sort((a, b) -> Integer.compare(b == null ? 0 : b.length(), a == null ? 0 : a.length()));
        for (String c : byLengthDesc) {
            if (StringUtils.hasText(c) && text.contains(c)) {
                return c;
            }
        }
        return null;
    }

    /**
     * 将中文/阿拉伯序号回复解析为候选列表对应项（借鉴 NLU 序数实体消歧思路）。
     *
     * @param text       用户回复文本（已 trim）
     * @param candidates 候选列表
     * @return 序号对应的候选名称；非序号表达或越界时返回 null
     */
    private String matchOrdinal(String text, List<String> candidates) {
        if (candidates == null || candidates.isEmpty() || text == null) {
            return null;
        }
        if (text.equals("最后一个")) {
            return candidates.get(candidates.size() - 1);
        }
        Matcher m = ORDINAL_PATTERN.matcher(text.trim());
        if (!m.matches()) {
            return null;
        }
        String numStr = m.group(1) != null ? m.group(1) : m.group(2);
        Integer index = chineseOrDigitToInt(numStr);
        if (index == null || index < 1 || index > candidates.size()) {
            return null;
        }
        return candidates.get(index - 1);
    }

    /**
     * 将 1~10 的中文数字或阿拉伯数字字符串转换为整数。
     *
     * @param s 数字字符串（如 "1"、"三"、"十"）
     * @return 整数值；无法识别返回 null
     */
    private Integer chineseOrDigitToInt(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignore) {
            String digits = "一二三四五六七八九";
            if (s.equals("十")) {
                return 10;
            }
            int idx = digits.indexOf(s.charAt(0));
            return idx >= 0 ? idx + 1 : null;
        }
    }

    /**
     * 从 MySQL 检索候选完整药品行，异常时降级为空列表。
     *
     * @param keyword 检索关键词
     * @param limit   候选条数上限
     * @return 候选药品列表
     */
    private List<MedicineLibrary> collectCandidateRows(String keyword, int limit) {
        try {
            List<MedicineLibrary> rows = drugKnowledgeQueryService.searchDrugCandidates(keyword, limit);
            return rows == null ? List.of() : rows;
        } catch (Exception e) {
            log.warn("MySQL 药品候选召回失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 从候选行集合提取不重复展示名（商品名优先、缺省通用名）。
     *
     * @param rows  候选药品行
     * @param limit 最大名称数
     * @return 展示名列表
     */
    private List<String> toDistinctDisplayNames(List<MedicineLibrary> rows, int limit) {
        Set<String> names = new LinkedHashSet<>();
        for (MedicineLibrary row : rows) {
            String name = displayName(row);
            if (StringUtils.hasText(name)) {
                names.add(name);
            }
            if (names.size() >= limit) {
                break;
            }
        }
        return new ArrayList<>(names);
    }

    /**
     * 在给定候选行里找出唯一精确命中完整商品名的不同药品记录。
     *
     * @param rows      检索候选行
     * @param drugTerm  提取出的药名提示
     * @param userText  用户原始输入
     * @return 唯一精确命中的记录；零条或多条时返回 null
     */
    private MedicineLibrary findUniqueExactTradeRow(List<MedicineLibrary> rows, String drugTerm, String userText) {
        Set<Long> matchedIds = new LinkedHashSet<>();
        MedicineLibrary matched = null;
        for (MedicineLibrary row : rows) {
            if (row == null || !StringUtils.hasText(row.getTradeName())) {
                continue;
            }
            String trade = row.getTradeName().trim();
            boolean exact = (StringUtils.hasText(drugTerm) && trade.equalsIgnoreCase(drugTerm.trim()))
                    || (userText != null && trade.length() >= 2 && userText.contains(trade));
            if (exact && DrugKnowledgeQueryService.hasUsableLabelFields(row)) {
                Long id = row.getId() != null ? row.getId() : (long) System.identityHashCode(row);
                if (matchedIds.add(id)) {
                    matched = row;
                }
            }
        }
        return matchedIds.size() == 1 ? matched : null;
    }

    /**
     * 按 CONFIRMED 状态中的主键/名称读取最新 MySQL 药品记录。
     *
     * @param state 已确认态药品状态
     * @return 药品库记录；不存在或异常返回 null
     */
    private MedicineLibrary findConfirmedDrug(DrugState state) {
        try {
            if (state.confirmedLibraryId != null) {
                MedicineLibrary byId = drugKnowledgeQueryService.getDrugById(state.confirmedLibraryId);
                if (byId != null) {
                    return byId;
                }
            }
            if (StringUtils.hasText(state.confirmedName)) {
                return drugKnowledgeQueryService.getDrugByName(state.confirmedName);
            }
        } catch (Exception e) {
            log.warn("读取已确认药品详情失败: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 安全读取工作流状态字符串。
     *
     * @param sessionId 会话 id
     * @return 状态字符串或 null
     */
    private String safeGetState(Long sessionId) {
        try {
            return stateStore.get(SCENE, sessionId);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 安全解析药品状态 JSON，格式异常返回 null 不阻断正常检索。
     *
     * @param raw 原始 JSON 字符串
     * @return DrugState 或 null
     */
    private DrugState parseDrugState(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return DrugState.from(raw);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 删除药品场景状态（异常忽略）。
     *
     * @param sessionId 会话 id
     */
    private void safeDeleteState(Long sessionId) {
        try {
            stateStore.delete(SCENE, sessionId);
        } catch (Exception ignore) {
            // 由 TTL 兜底过期
        }
    }

    /**
     * 发送带候选列表的固定确认提示（保持原有固定回复下发、quick_reply 落库与失败清状态补偿行为）。
     *
     * @param context   请求上下文
     * @param prompt    正文提示
     * @param question  快捷选项问题文案
     * @param options   快捷选项
     */
    private void sendCandidateReply(HandlerContext context, String prompt, String question,
                                    List<WorkflowHandlerSupport.Option> options) {
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), prompt,
                context.rateKey(), context.rateCountBefore(),
                () -> support.sendQuickReply(context.emitter(), context.cancelled(), question, options,
                        () -> safeDeleteState(context.sessionId())),
                support.quickReplyPayload(question, options));
    }

    /**
     * 下发一段无卡片的固定文本回复。
     *
     * @param context    请求上下文
     * @param text       回复正文
     * @param beforeEnd  close 前回调（可空）
     */
    private void sendPlainReply(HandlerContext context, String text, Runnable beforeEnd) {
        support.sendFixedReply(context.userId(), context.session(), context.request(), context.emitter(),
                context.cancelled(), context.reqMsgId(), context.respMsgId(), text,
                context.rateKey(), context.rateCountBefore(), beforeEnd, null);
    }

    /**
     * 获取药品展示名（商品名优先，其次通用名）。
     *
     * @param row 药品库记录
     * @return 非 null 展示名
     */
    private String displayName(MedicineLibrary row) {
        if (row == null) {
            return "";
        }
        if (StringUtils.hasText(row.getTradeName())) {
            return row.getTradeName().trim();
        }
        return row.getGenericName() == null ? "" : row.getGenericName().trim();
    }

    /**
     * 将餐时字典值转换为中文说明。
     *
     * @param mealTiming before/after/empty/none 或空
     * @return 中文餐时标签（无特殊要求返回空串）
     */
    private String mealTimingLabel(String mealTiming) {
        if (mealTiming == null) {
            return "";
        }
        return switch (mealTiming.trim()) {
            case "before" -> "建议饭前服用";
            case "after" -> "建议饭后服用";
            case "empty" -> "建议空腹服用";
            default -> "";
        };
    }

    /**
     * 判断文本是否包含任一关键词。
     *
     * @param text  输入文本
     * @param words 关键词
     * @return 命中任一关键词返回 true
     */
    private boolean containsAny(String text, String... words) {
        if (text == null) {
            return false;
        }
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
