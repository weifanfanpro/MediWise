package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_AI_CHAT;

/**
 * Agent 工作流分发器：意图识别模型先归类用户提问，再路由到具体板块。
 *
 * <p>路由结果三种走向：</p>
 * <ul>
 *   <li>HANDLED：板块自行完整回复（无关问题拒答 / 提醒工具对话 / 知识库未收录药品 / 健康引导首问），
 *       直接走 SSE 协议并持久化，不再调用下游大模型；</li>
 *   <li>PASS：板块已注入额外 system 上下文（如健康主题），继续原有流式问答；</li>
 *   <li>识别失败：静默回退原有直聊流程。</li>
 * </ul>
 *
 * @author mediwise
 * @date 2026/12/17
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWorkflowDispatcher {

    private final WorkflowProperties workflowProperties;
    private final AgentPromptProperties promptProperties;
    private final AgentRagChatService ragChatService;
    private final AiProperties aiProperties;
    private final RedisUtil redisUtil;
    private final AiChatSessionMapper sessionMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;
    private final ReminderService reminderService;
    @Qualifier("workflowRouterChatModel")
    private final OpenAiChatModel routerChatModel;
    @Qualifier("workflowAgentChatModel")
    private final OpenAiChatModel agentChatModel;

    /** 健康知识引导状态缓存前缀 */
    private static final String REDIS_GUIDE_STATE = "ai:wf:guide:";

    /** 药品咨询候选确认状态缓存前缀 */
    private static final String REDIS_DRUG_CONFIRM = "ai:wf:drug_confirm:";

    /** 路由结果：handled=true 表示分发器已完整回复，调用方无需再走模型 */
    public record RouteResult(boolean handled,
                              String drugNameHint,
                              List<JSONObject> extraSystemMessages,
                              Runnable afterFinish,
                              JSONObject drugCard,
                              JSONObject quickReply) {
        public RouteResult(boolean handled,
                           String drugNameHint,
                           List<JSONObject> extraSystemMessages,
                           Runnable afterFinish) {
            this(handled, drugNameHint, extraSystemMessages, afterFinish, null, null);
        }

        public static RouteResult pass() {
            return new RouteResult(false, null, List.of(), null);
        }
    }

    private record IntentResult(ChatIntent intent, String drugName) {
    }

    private record Option(String label, String value) {
    }

    /**
     * 工作流入口：在流式任务线程内调用（含意图识别阻塞调用）。
     *
     * @return 路由结果；handled=true 时 SSE 已完整发出并持久化
     */
    public RouteResult dispatch(String userId,
                                AiChatSession session,
                                AiChatSendRequest request,
                                SseEmitter emitter,
                                AtomicBoolean cancelled,
                                int reqMsgId,
                                int respMsgId,
                                String rateCountBefore) {
        IntentResult intent;
        try {
            intent = classify(session, request.getMessage());
        } catch (Exception e) {
            log.warn("意图识别失败，回退直聊流程: {}", e.getMessage());
            return RouteResult.pass();
        }
        if (intent == null || intent.intent() == null) {
            return RouteResult.pass();
        }

        String rateKey = REDIS_RATE_AI_CHAT + userId;
        log.info("workflow route: session={}, intent={}, drug={}", session.getId(), intent.intent(), intent.drugName());

        // 非健康问答 / 非药品咨询意图进入时，清掉残留的引导状态
        if (intent.intent() != ChatIntent.HEALTH_QA) {
            redisUtil.delete(REDIS_GUIDE_STATE + session.getId());
        }
        if (intent.intent() != ChatIntent.DRUG_CONSULT) {
            redisUtil.delete(REDIS_DRUG_CONFIRM + session.getId());
        }

        switch (intent.intent()) {
            case CHITCHAT -> {
                JSONObject sys = JSONUtil.createObj().set("role", "system").set("content",
                        "用户正在进行日常闲聊或通用问答。请以依尼的身份自然、友好地回应，"
                                + "可以聊生活、情绪、常识或一般知识，不需要拒答，也不需要强行转到医疗话题。"
                                + "回答简洁口语化；只有用户主动咨询用药或健康问题时，才提供相应专业建议。");
                return new RouteResult(false, null, List.of(sys), null);
            }
            case REMINDER_SETUP -> {
                String reply = runReminderAgent(session, request.getMessage());
                sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                        reply, rateKey, rateCountBefore, null);
                return new RouteResult(true, null, List.of(), null);
            }
            case DRUG_CONSULT -> {
                String drugKey = REDIS_DRUG_CONFIRM + session.getId();
                String pendingRaw = redisUtil.get(drugKey);
                if (StringUtils.hasText(pendingRaw)) {
                    RouteResult confirmed = resolveDrugConfirm(
                            session, request, emitter, cancelled, reqMsgId, respMsgId,
                            rateKey, rateCountBefore, pendingRaw);
                    if (confirmed != null) {
                        return confirmed;
                    }
                }

                // 检索多个候选药品（不直接默认第一个），先让用户确认
                List<Document> candidates = ragChatService.retrieveDrugCandidates(
                        request.getMessage(), intent.drugName(),
                        workflowProperties.getDrugCandidateCount(), workflowProperties.getDrugBroadMatchScore());
                if (candidates == null || candidates.isEmpty()) {
                    String drug = StringUtils.hasText(intent.drugName()) ? intent.drugName() : "该药品";
                    String reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", drug);
                    sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                            reply, rateKey, rateCountBefore, null);
                    return new RouteResult(true, null, List.of(), null);
                }

                List<Option> options = new ArrayList<>();
                for (Document doc : candidates) {
                    Map<String, Object> meta = doc.getMetadata() != null ? doc.getMetadata() : Map.of();
                    String name = StringUtils.hasText(str(meta.get("drug_name")))
                            ? str(meta.get("drug_name"))
                            : str(meta.get("trade_name"));
                    if (StringUtils.hasText(name)) {
                        options.add(new Option(name, name));
                    }
                }
                String noMatchLabel = workflowProperties.getDrugNoMatchOption();
                options.add(new Option(noMatchLabel, noMatchLabel));

                redisUtil.set(drugKey, JSONUtil.createObj()
                        .set("query", request.getMessage())
                        .set("candidates", options.subList(0, options.size() - 1).stream().map(Option::value).toList())
                        .toString(), workflowProperties.getGuideStateTtlMinutes(), TimeUnit.MINUTES);

                String prompt = candidates.size() == 1
                        ? "找到 1 个可能相关的药品，请确认是不是你要问的："
                        : workflowProperties.getDrugConfirmPrompt();
                String quickQuestion = "点选后我会给出该药品的详细说明；如果都不是，请选择最后一项。";
                sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                        prompt, rateKey, rateCountBefore,
                        () -> sendQuickReply(emitter, cancelled, quickQuestion, options, drugKey),
                        quickReplyPayload(quickQuestion, options));
                return new RouteResult(true, null, List.of(), null);
            }
            case HEALTH_QA -> {
                return handleGuide(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                        rateKey, rateCountBefore);
            }
            default -> {
                return RouteResult.pass();
            }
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
        ChatIntent intent;
        try {
            intent = ChatIntent.valueOf(json.getStr("intent", ""));
        } catch (IllegalArgumentException e) {
            return null;
        }
        String drugName = json.getStr("drugName", "");
        return new IntentResult(intent, StringUtils.hasText(drugName) ? drugName.trim() : "");
    }

    private String buildRouterPrompt(AiChatSession session, String message) {
        String template = StringUtils.hasText(promptProperties.getWorkflowRouter())
                ? promptProperties.getWorkflowRouter()
                : DEFAULT_ROUTER_PROMPT;
        return template.replace("{history}", recentHistory(session)).replace("{message}", message);
    }

    private String recentHistory(AiChatSession session) {
        if (!StringUtils.hasText(session.getMessages())) {
            return "（无）";
        }
        try {
            JSONArray arr = JSONUtil.parseArray(session.getMessages());
            StringBuilder sb = new StringBuilder();
            int from = Math.max(0, arr.size() - 6);
            for (int i = from; i < arr.size(); i++) {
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

            只输出一个 JSON 对象，不要输出任何其他内容：{"intent":"DRUG_CONSULT/HEALTH_QA/REMINDER_SETUP/CHITCHAT 之一","drugName":"药名或空字符串"}
            """;

    // ---------------------------------------------------------------- 健康知识引导

    /**
     * 处理「药品候选确认」这一轮的回复：
     * <ul>
     *   <li>点选候选药名 → 检索该药、下发 drug_card，并携带最初问题继续流式回答；</li>
     *   <li>点选「都不是」→ 清空待确认状态，引导重新输入；</li>
     *   <li>其他输入（可能换了新药名）→ 返回 null，按新问题重新检索。</li>
     * </ul>
     */
    private RouteResult resolveDrugConfirm(AiChatSession session,
                                           AiChatSendRequest request,
                                           SseEmitter emitter,
                                           AtomicBoolean cancelled,
                                           int reqMsgId,
                                           int respMsgId,
                                           String rateKey,
                                           String rateCountBefore,
                                           String pendingRaw) {
        String drugKey = REDIS_DRUG_CONFIRM + session.getId();
        JSONObject pending = JSONUtil.parseObj(pendingRaw);
        String originalQuery = pending.getStr("query", "");
        List<String> candidates = JSONUtil.toList(pending.getStr("candidates", "[]"), String.class);
        String text = request.getMessage() == null ? "" : request.getMessage().trim();
        if (text.isEmpty()) {
            return null;
        }

        if (text.equals(workflowProperties.getDrugNoMatchOption())) {
            redisUtil.delete(drugKey);
            sendFixedReply(session.getUserId(), session, request, emitter, cancelled, reqMsgId, respMsgId,
                    "好的，请直接输入你想了解的药品名称（通用名或商品名），我重新帮你查。",
                    rateKey, rateCountBefore, null);
            return new RouteResult(true, null, List.of(), null);
        }

        String confirmed = matchCandidate(text, candidates);
        if (confirmed == null) {
            return null;
        }
        redisUtil.delete(drugKey);

        List<Document> hits = ragChatService.retrieveDrug(confirmed);
        if (hits == null || hits.isEmpty()) {
            String reply = workflowProperties.getDrugNotFoundReply().replace("{drug}", confirmed);
            sendFixedReply(session.getUserId(), session, request, emitter, cancelled, reqMsgId, respMsgId,
                    reply, rateKey, rateCountBefore, null);
            return new RouteResult(true, null, List.of(), null);
        }
        JSONObject cardEvent = buildDrugCard(hits.get(0));
        try {
            sendEvent(emitter, cancelled, "drug_card", cardEvent.toString());
        } catch (Exception e) {
            log.warn("drug_card 下发失败，降级为纯文本: {}", e.getMessage());
        }
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content",
                "用户已确认要咨询的药品是「" + confirmed + "」，其最初的问题是：「" + originalQuery + "」。"
                        + "请严格依据该药品的说明书资料回答最初的问题；若资料不足以回答，请如实说明。");
        return new RouteResult(false, confirmed, List.of(sys), null, cardEvent.getJSONObject("card"), null);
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

    // ---------------------------------------------------------------- 健康知识引导

    private RouteResult handleGuide(String userId,
                                    AiChatSession session,
                                    AiChatSendRequest request,
                                    SseEmitter emitter,
                                    AtomicBoolean cancelled,
                                    int reqMsgId,
                                    int respMsgId,
                                    String rateKey,
                                    String rateCountBefore) {
        String key = REDIS_GUIDE_STATE + session.getId();
        String raw = redisUtil.get(key);
        List<Option> topics = parseGuideTopics();

        // 首次进入健康知识问答：不直接作答，先给方向选项引导用户
        if (!StringUtils.hasText(raw)) {
            redisUtil.set(key, JSONUtil.createObj().set("step", "TOPIC").toString(),
                    workflowProperties.getGuideStateTtlMinutes(), TimeUnit.MINUTES);
            String quickQuestion = "你想了解哪方面的健康知识？也可以直接输入你的问题。";
            sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                    "健康知识涉及面很广，为了给你更准确的解答，先选一个想了解的方向吧～",
                    rateKey, rateCountBefore,
                    () -> sendQuickReply(emitter, cancelled, quickQuestion, topics, key),
                    quickReplyPayload(quickQuestion, topics));
            return new RouteResult(true, null, List.of(), null);
        }

        JSONObject state = JSONUtil.parseObj(raw);
        String step = state.getStr("step", "TOPIC");
        if (!"TOPIC".equals(step)) {
            // 追问阶段：直接放行给模型
            redisUtil.delete(key);
            return RouteResult.pass();
        }

        // 用户在回答主题问题
        String topic = matchTopic(request.getMessage(), topics);
        redisUtil.delete(key);
        String guideNote = (topic != null)
                ? "用户通过引导选择的健康主题是「" + topic + "」。请围绕该主题、结合知识库作答，语言通俗易懂，结尾给 1-2 条实用的生活建议。"
                : "用户直接描述的健康问题如下，请结合知识库作答，语言通俗易懂，结尾给 1-2 条实用的生活建议。";
        JSONObject sys = JSONUtil.createObj().set("role", "system").set("content", guideNote);
        String followupQuestion = "这个回答对你有帮助吗？还可以继续问我：";
        List<Option> followupOptions = List.of(new Option("再详细讲讲", "再详细讲讲"),
                new Option("换个健康问题", "换个健康问题"),
                new Option("帮我设置用药提醒", "帮我设置用药提醒"),
                new Option("结束咨询", "结束咨询"));
        Runnable afterFinish = () -> {
            redisUtil.set(key, JSONUtil.createObj().set("step", "FOLLOWUP").toString(),
                    workflowProperties.getGuideStateTtlMinutes(), TimeUnit.MINUTES);
            sendQuickReply(emitter, cancelled, followupQuestion, followupOptions, key);
        };
        return new RouteResult(false, null, List.of(sys), afterFinish,
                null, quickReplyPayload(followupQuestion, followupOptions));
    }

    private List<Option> parseGuideTopics() {
        List<Option> options = new ArrayList<>();
        for (String pair : workflowProperties.getGuideTopics().split(",")) {
            String[] kv = pair.split("\\|", 2);
            if (kv.length == 2 && StringUtils.hasText(kv[0].trim())) {
                options.add(new Option(kv[0].trim(), kv[1].trim()));
            }
        }
        return options;
    }

    private String matchTopic(String message, List<Option> topics) {
        if (message == null) {
            return null;
        }
        String text = message.trim();
        for (Option o : topics) {
            if (text.equals(o.label()) || text.equals(o.value())) {
                return o.label();
            }
        }
        for (Option o : topics) {
            if (!text.isEmpty() && o.label().contains(text)) {
                return o.label();
            }
        }
        return null;
    }

    private void sendQuickReply(SseEmitter emitter,
                                AtomicBoolean cancelled,
                                String question,
                                List<Option> options,
                                String stateKey) {
        try {
            if (cancelled.get()) {
                return;
            }
            sendEvent(emitter, cancelled, "quick_reply", quickReplyPayload(question, options).toString());
        } catch (Exception e) {
            redisUtil.delete(stateKey);
            log.warn("quick_reply 下发失败: {}", e.getMessage());
        }
    }

    private JSONObject quickReplyPayload(String question, List<Option> options) {
        JSONArray arr = JSONUtil.createArray();
        for (Option o : options) {
            arr.put(JSONUtil.createObj().set("label", o.label()).set("value", o.value()));
        }
        return JSONUtil.createObj().set("question", question).set("options", arr);
    }

    // ---------------------------------------------------------------- 用药提醒 Agent

    private String runReminderAgent(AiChatSession session, String message) {
        try {
            ReminderTools tools = new ReminderTools(
                    session.getUserId(), userMedicineMapper, reminderMapper, reminderService);
            MessageWindowChatMemory memory = MessageWindowChatMemory.builder()
                    .maxMessages(20)
                    .build();
            String system = StringUtils.hasText(promptProperties.getWorkflowReminderSystem())
                    ? promptProperties.getWorkflowReminderSystem()
                    : DEFAULT_REMINDER_SYSTEM;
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
            log.error("提醒设置 Agent 调用失败: {}", e.getMessage(), e);
            return "抱歉，提醒设置出了点小状况，请稍后再试，或到「提醒」页手动设置。";
        }
    }

    /** 把会话历史灌进 Agent 记忆，保证多轮上下文连贯（上限最近 10 条） */
    private void seedMemory(AiChatSession session, MessageWindowChatMemory memory) {
        if (!StringUtils.hasText(session.getMessages())) {
            return;
        }
        try {
            JSONArray arr = JSONUtil.parseArray(session.getMessages());
            int from = Math.max(0, arr.size() - 10);
            for (int i = from; i < arr.size(); i++) {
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
            你是用药助手「依尼」的提醒设置专员，通过对话帮用户创建、查询用药提醒。规则：
            1. 一次只问一个缺失的信息，语气亲切简短，不要长篇大论；
            2. 药品必须在用户药箱中，设置前先调用 listMedicines 确认药品及对应 id，药名模糊时让用户确认；
            3. 信息齐全后调用 createReminderPlan 创建，并把结果口语化地告诉用户（药品、时间、剂量、重复规则）；
            4. 时刻格式必须是 HH:mm；repeatMode 只能 everyday/weekdays/custom；mealTiming 只能 none/before/after/empty；
            5. 创建成功后提醒用户可在 App 的「提醒」页面查看和管理；
            6. 若用户要删除提醒，先调用 listReminders 让其确认后再操作（删除功能暂引导到「提醒」页手动完成）。
            """;

    // ---------------------------------------------------------------- 药品小卡片

    private JSONObject buildDrugCard(Document doc) {
        Map<String, Object> meta = doc.getMetadata() != null ? doc.getMetadata() : Map.of();
        String drug = str(meta.get("drug_name"));
        String trade = str(meta.get("trade_name"));
        String generic = str(meta.get("generic_name"));
        String section = str(meta.get("section"));
        String text = doc.getText() != null ? doc.getText().trim() : "";
        String summary = text.length() > 150 ? text.substring(0, 150) + "…" : text;
        JSONObject card = JSONUtil.createObj()
                .set("name", StringUtils.hasText(drug) ? drug : (StringUtils.hasText(trade) ? trade : "药品信息"))
                .set("tradeName", trade)
                .set("genericName", generic)
                .set("section", section)
                .set("summary", summary);
        if (doc.getScore() != null) {
            card.set("score", Math.round(doc.getScore() * 1000) / 1000.0);
        }
        return JSONUtil.createObj().set("card", card);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    // ---------------------------------------------------------------- SSE 固定回复

    /**
     * 以 DeepSeek 协议格式下发一段固定文本并收尾（ready → 正文片段 → 结束 → close），
     * 同时把问答持久化进会话并计入限流。beforeFinish 在正文之后、close 之前触发（如下发 quick_reply）。
     */
    private void sendFixedReply(String userId,
                                AiChatSession session,
                                AiChatSendRequest request,
                                SseEmitter emitter,
                                AtomicBoolean cancelled,
                                int reqMsgId,
                                int respMsgId,
                                String text,
                                String rateKey,
                                String rateCountBefore,
                                Runnable beforeFinish) {
        sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                text, rateKey, rateCountBefore, beforeFinish, null);
    }

    private void sendFixedReply(String userId,
                                AiChatSession session,
                                AiChatSendRequest request,
                                SseEmitter emitter,
                                AtomicBoolean cancelled,
                                int reqMsgId,
                                int respMsgId,
                                String text,
                                String rateKey,
                                String rateCountBefore,
                                Runnable beforeFinish,
                                JSONObject quickReply) {
        try {
            sendEvent(emitter, cancelled, "ready", JSONUtil.createObj()
                    .set("session_id", session.getId())
                    .set("request_message_id", reqMsgId)
                    .set("response_message_id", respMsgId)
                    .set("model_type", "default")
                    .toString());

            JSONObject frag = JSONUtil.createObj()
                    .set("id", 1)
                    .set("type", "RESPONSE")
                    .set("content", text)
                    .set("references", JSONUtil.createArray())
                    .set("stage_id", 1);
            JSONObject responseObj = JSONUtil.createObj()
                    .set("message_id", respMsgId)
                    .set("parent_id", reqMsgId)
                    .set("model", aiProperties.getDeepseekModel())
                    .set("role", "ASSISTANT")
                    .set("thinking_enabled", false)
                    .set("status", "FINISHED")
                    .set("accumulated_token_usage", 0)
                    .set("inserted_at", System.currentTimeMillis() / 1000.0)
                    .set("search_enabled", false)
                    .set("fragments", JSONUtil.createArray().put(frag))
                    .set("conversation_mode", "DEFAULT");
            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("v", JSONUtil.createObj().set("response", responseObj))
                    .toString());

            if (beforeFinish != null) {
                beforeFinish.run();
            }

            double endSec = System.currentTimeMillis() / 1000.0;
            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("p", "response")
                    .set("o", "BATCH")
                    .set("v", JSONUtil.createArray()
                            .put(JSONUtil.createObj().set("p", "quasi_status").set("v", "FINISHED")))
                    .toString());
            sendEvent(emitter, cancelled, "update_chat_status", JSONUtil.createObj()
                    .set("generated_at", endSec)
                    .set("mute", JSONUtil.createObj())
                    .set("quotas", JSONUtil.createArray())
                    .toString());
            sendEvent(emitter, cancelled, "update_session", JSONUtil.createObj()
                    .set("updated_at", endSec)
                    .toString());
            sendEvent(emitter, cancelled, "title", JSONUtil.createObj()
                    .set("content", session.getTitle())
                    .toString());
            sendEvent(emitter, cancelled, "close", JSONUtil.createObj()
                    .set("click_behavior", "none")
                    .set("auto_resume", false)
                    .toString());
            emitter.complete();
        } catch (Exception e) {
            if (!cancelled.get()) {
                log.warn("固定回复下发失败: {}", e.getMessage());
            }
        }

        // 持久化问答 + 限流计数
        persistExchange(session, request.getMessage(), text, quickReply);
        redisUtil.increment(rateKey);
        if (rateCountBefore == null) {
            redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
        }
    }

    /** 追加一轮问答到会话历史（system 不入库；卡片与引导选项随助手消息保存） */
    private void persistExchange(AiChatSession session, String userText, String assistantText, JSONObject quickReply) {
        try {
            JSONArray arr = StringUtils.hasText(session.getMessages())
                    ? JSONUtil.parseArray(session.getMessages())
                    : JSONUtil.createArray();
            arr.put(JSONUtil.createObj().set("role", "user").set("content", userText));
            JSONObject assistant = JSONUtil.createObj().set("role", "assistant").set("content", assistantText);
            if (quickReply != null) {
                assistant.set("quickReplyQuestion", quickReply.getStr("question"));
                assistant.set("quickReplies", quickReply.getJSONArray("options"));
            }
            arr.put(assistant);
            session.setMessages(arr.toString());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
            redisUtil.delete("ai:chat:sessions:" + session.getUserId());
        } catch (Exception e) {
            log.warn("工作流会话持久化失败: {}", e.getMessage());
        }
    }

    private void sendEvent(SseEmitter emitter, AtomicBoolean cancelled, String name, String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.send(SseEmitter.event().name(name).data(json));
    }

    private void sendData(SseEmitter emitter, AtomicBoolean cancelled, String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.send(SseEmitter.event().data(json));
    }
}
