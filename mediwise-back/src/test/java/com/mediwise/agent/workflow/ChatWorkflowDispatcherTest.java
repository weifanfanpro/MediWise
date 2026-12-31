package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.MedicineMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 工作流分发器路由与多轮澄清回归测试：按钮快路径、持续追问不重复、候选直达、安全降级、
 * 多药/提醒混合处理、状态后置清理与全路径埋点。全部使用内存状态存储与 Mock，不依赖外部中间件。
 *
 * @author mediwise
 * @date 2026/12/30
 */
class ChatWorkflowDispatcherTest {

    /** 内存状态存储，模拟 Redis 按场景+会话存取与删除 */
    private Map<String, String> storeMap;

    /** 工作流参数配置（使用默认阈值 0.65 与分差 0.15） */
    private WorkflowProperties props;

    /** 分诊模型 Mock */
    private OpenAiChatModel routerModel;

    /** 药品查询服务 Mock */
    private DrugKnowledgeQueryService drugQuery;

    /** 埋点服务 Mock */
    private WorkflowTraceService traceService;

    /** 会话消息服务 Mock */
    private ConversationMessageService messageService;

    /** 药品档案 Mapper Mock */
    private MedicineMapper medicineMapper;

    /** 预置板块处理器列表，可在测试中替换单个意图的实现 */
    private List<WorkflowHandler> handlerList;

    /** 捕获式 SSE 发射器 */
    private TestEmitter emitter;

    /** 测试会话固定主键 */
    private static final Long SESSION_ID = 100L;

    /**
     * 初始化每个用例的公共 Mock 与内存状态存储，默认药品检索返回空列表避免误命中。
     */
    @BeforeEach
    void setUp() {
        storeMap = new HashMap<>();
        props = new WorkflowProperties();
        routerModel = mock(OpenAiChatModel.class);
        drugQuery = mock(DrugKnowledgeQueryService.class);
        traceService = mock(WorkflowTraceService.class);
        messageService = mock(ConversationMessageService.class);
        medicineMapper = mock(MedicineMapper.class);
        emitter = new TestEmitter();
        handlerList = new ArrayList<>();
        when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of());
        when(messageService.modelHistory(anyLong(), anyInt())).thenReturn(JSONUtil.createArray());
    }

    /**
     * 构建内存版 WorkflowStateStore 接口实现，所有读写真实作用于 storeMap。
     *
     * @return WorkflowStateStore 实例
     */
    private WorkflowStateStore inMemoryStore() {
        return new WorkflowStateStore() {
            @Override
            public String get(String scene, Long sessionId) {
                return storeMap.get(scene + ":" + sessionId);
            }

            @Override
            public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) {
                storeMap.put(scene + ":" + sessionId, stateJson);
            }

            @Override
            public void delete(String scene, Long sessionId) {
                storeMap.remove(scene + ":" + sessionId);
            }
        };
    }

    /**
     * 创建真实的公共支撑对象（内部 Redis 与 Mapper 用 Mock）。
     *
     * @return WorkflowHandlerSupport 实例
     */
    private WorkflowHandlerSupport support() {
        return new WorkflowHandlerSupport(props, new AiProperties(), mock(RedisUtil.class),
                mock(AiChatSessionMapper.class), mock(ConversationMessageService.class),
                mock(MedicineLibraryMapper.class));
    }

    /**
     * 组装分发器，并放入测试可控的记录型 handler。
     *
     * @param handlers 测试 handler 列表（至少覆盖所需意图）
     * @return ChatWorkflowDispatcher 实例
     */
    private ChatWorkflowDispatcher dispatcherWithHandlers(WorkflowHandler... handlers) {
        for (WorkflowHandler h : handlers) {
            handlerList.removeIf(existing -> existing.intent() == h.intent());
            handlerList.add(h);
        }
        return new ChatWorkflowDispatcher(new AgentPromptProperties(), inMemoryStore(), traceService,
                messageService, props, support(), drugQuery, routerModel, handlerList, medicineMapper);
    }

    /**
     * 执行一次 dispatch 测试调用。
     *
     * @param d        分发器实例
     * @param message  用户消息文本
     * @param actionId 可选动作标识
     * @return RouteResult 结果
     */
    private ChatWorkflowDispatcher.RouteResult runDispatch(ChatWorkflowDispatcher d, String message, String actionId) {
        AiChatSession session = new AiChatSession();
        session.setId(SESSION_ID);
        session.setUserId("user_1");
        session.setTitle("测试会话");
        AiChatSendRequest req = new AiChatSendRequest();
        req.setSessionId(SESSION_ID);
        req.setMessage(message);
        req.setActionId(actionId);
        return d.dispatch("user_1", session, req, emitter, new AtomicBoolean(false), 1, 2, null);
    }

    /**
     * 创建一个记录调用次数与最后一次上下文的假板块处理器。
     *
     * @param intent   所属意图
     * @param behavior 自定义处理逻辑（可返回 PASS 或抛异常）
     * @return 测试用 WorkflowHandler
     */
    private RecordingHandler recordingHandler(ChatIntent intent, java.util.function.Function<HandlerContext, ChatWorkflowDispatcher.RouteResult> behavior) {
        RecordingHandler h = new RecordingHandler(intent, behavior);
        handlerList.removeIf(existing -> existing.intent() == intent);
        handlerList.add(h);
        return h;
    }

    /**
     * 构造带默认回复行为的假板块处理器：直接标记 handled=true。
     *
     * @param intent 所属意图
     * @return 测试用 RecordingHandler
     */
    private RecordingHandler handledHandler(ChatIntent intent) {
        return recordingHandler(intent, ctx -> new ChatWorkflowDispatcher.RouteResult(true, null, List.of(), null));
    }

    /**
     * 包装模型 JSON 文本为 LangChain4j ChatResponse。
     *
     * @param json 模型返回的正文 JSON
     * @return ChatResponse 实例
     */
    private ChatResponse llmJson(String json) {
        return ChatResponse.builder().aiMessage(AiMessage.from(json))
                .tokenUsage(new TokenUsage(20, 40, 60)).build();
    }

    /**
     * 直接往内存状态存储写入指定场景 JSON。
     *
     * @param scene 场景标识
     * @param json  状态 JSON 字符串
     */
    private void seedState(String scene, String json) {
        storeMap.put(scene + ":" + SESSION_ID, json);
    }

    @Test
    void action_id_fast_path_skips_llm() {
        RecordingHandler reminder = handledHandler(ChatIntent.REMINDER_SETUP);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(reminder);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "确认创建提醒", "REMINDER_CONFIRM");

        assertTrue(result.handled());
        assertEquals(1, reminder.calls);
        verify(routerModel, never()).chat(any(ChatRequest.class));
    }

    @Test
    void legacy_reminder_button_value_fast_path_without_llm() {
        seedState("reminder", JSONUtil.createObj().set("kind", "create").set("summary", "每日一次").toString());
        RecordingHandler reminder = handledHandler(ChatIntent.REMINDER_SETUP);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(reminder);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, props.getReminderConfirmOption(), null);

        assertTrue(result.handled());
        assertEquals(1, reminder.calls);
        verify(routerModel, never()).chat(any(ChatRequest.class));
    }

    @Test
    void low_confidence_asks_custom_clarify_once_no_second_classify() {
        String modelOut = """
                {"intents":["HEALTH_QA","DRUG_CONSULT"],"drugNames":[],"scores":{"HEALTH_QA":0.4,"DRUG_CONSULT":0.35,"REMINDER_SETUP":0.2,"CHITCHAT":0.05},
                "confidence":0.4,"clarifyQuestion":"“三天了”信息有点少，是身体不舒服三天了，还是吃药三天了？",
                "candidates":[{"label":"不舒服三天了","query":"身体不舒服持续三天了，想咨询护理","intent":"HEALTH_QA"},
                {"label":"吃药三天了","query":"吃药已经三天了，想咨询药品","intent":"DRUG_CONSULT"}]}
                """;
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(modelOut));
        RecordingHandler health = handledHandler(ChatIntent.HEALTH_QA);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(health);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "三天了", null);

        assertTrue(result.handled());
        verify(routerModel, times(1)).chat(any(ChatRequest.class));
        assertEquals(0, health.calls);
        assertTrue(emitter.content().contains("“三天了”信息有点少"));
        JSONObject saved = JSONUtil.parseObj(storeMap.get("router:" + SESSION_ID));
        assertTrue(saved.getBool("pending"));
        assertEquals(List.of("三天了"), saved.getJSONArray("utterances").toList(String.class));
    }

    @Test
    void clarify_free_text_accumulates_and_continues_when_still_uncertain() {
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(
                llmJson("""
                        {"intents":["HEALTH_QA","DRUG_CONSULT"],"scores":{"HEALTH_QA":0.42,"DRUG_CONSULT":0.4,"REMINDER_SETUP":0.1,"CHITCHAT":0.08},
                        "clarifyQuestion":"是身体不舒服还是吃药相关的事？","candidates":[]}
                        """),
                llmJson("""
                        {"intents":["HEALTH_QA"],"scores":{"HEALTH_QA":0.5,"DRUG_CONSULT":0.45,"REMINDER_SETUP":0.03,"CHITCHAT":0.02},
                        "clarifyQuestion":"想了解失眠怎么调理，还是想找助眠的药？","candidates":[]}
                        """));
        ChatWorkflowDispatcher d = dispatcherWithHandlers(handledHandler(ChatIntent.HEALTH_QA));

        runDispatch(d, "三天了", null);
        ChatWorkflowDispatcher.RouteResult second = runDispatch(d, "晚上睡不着", null);

        assertTrue(second.handled());
        assertTrue(emitter.content().contains("想了解失眠怎么调理，还是想找助眠的药？"));
        verify(routerModel, times(2)).chat(any(ChatRequest.class));
        JSONObject saved = JSONUtil.parseObj(storeMap.get("router:" + SESSION_ID));
        assertEquals(List.of("三天了", "晚上睡不着"), saved.getJSONArray("utterances").toList(String.class));
        assertEquals(2, saved.getJSONArray("askedQuestions").size());

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(routerModel, times(2)).chat(captor.capture());
        String secondPrompt = ((UserMessage) captor.getAllValues().get(1).messages().get(0)).singleText();
        assertTrue(secondPrompt.contains("三天了"));
        assertTrue(secondPrompt.contains("晚上睡不着"));
        assertTrue(secondPrompt.contains("是身体不舒服还是吃药相关的事？"));
    }

    @Test
    void clarify_repeated_question_replaced_by_progressive_fallback() {
        String asked = "你是不是想问吃药的事？";
        seedState("router", JSONUtil.createObj().set("type", "router").set("pending", true)
                .set("utterances", List.of("三天了")).set("askedQuestions", List.of(asked))
                .set("lastQuestion", asked).set("candidates", List.of()).toString());
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"scores\":{\"DRUG_CONSULT\":0.5,\"HEALTH_QA\":0.48,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01},\"clarifyQuestion\":\"" + asked + "\",\"candidates\":[]}"));
        ChatWorkflowDispatcher d = dispatcherWithHandlers();

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "就是不太舒服", null);

        assertTrue(result.handled());
        String reply = emitter.content();
        assertFalse(reply.contains(asked), "不应原样重发已经问过的问题");
        JSONObject saved = JSONUtil.parseObj(storeMap.get("router:" + SESSION_ID));
        assertEquals(2, saved.getJSONArray("askedQuestions").size());
        assertTrue(saved.getBool("pending"));
    }

    @Test
    void clarify_resolves_with_combined_summary_without_overwriting_user_message() {
        seedState("router", JSONUtil.createObj().set("type", "router").set("pending", true)
                .set("utterances", List.of("三天了")).set("askedQuestions", List.of("具体是什么情况？"))
                .set("lastQuestion", "具体是什么情况？").set("candidates", List.of()).toString());
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.94,\"HEALTH_QA\":0.04,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}"));
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "发烧吃布洛芬", null);

        assertTrue(result.handled());
        assertEquals(1, drug.calls);
        assertNull(storeMap.get("router:" + SESSION_ID), "澄清达标后应立即清理 router 状态");
        assertEquals("布洛芬", drug.lastContext.drugNameHint());
        assertTrue(drug.lastContext.contextSummary().contains("三天了"));
        assertTrue(drug.lastContext.contextSummary().contains("发烧吃布洛芬"));
        assertEquals("发烧吃布洛芬", drug.lastContext.request().getMessage(), "用户原始 message 不应被篡改");
    }

    @Test
    void clarify_candidate_label_click_uses_full_query_without_llm() {
        String modelOut = """
                {"intents":["HEALTH_QA"],"scores":{"HEALTH_QA":0.4,"DRUG_CONSULT":0.35,"REMINDER_SETUP":0.2,"CHITCHAT":0.05},
                "clarifyQuestion":"你是想咨询不舒服还是药？",
                "candidates":[{"label":"不舒服三天了","query":"身体不舒服持续三天了，想了解护理方法","intent":"HEALTH_QA"}]}
                """;
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(modelOut));
        RecordingHandler health = handledHandler(ChatIntent.HEALTH_QA);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(health);

        runDispatch(d, "三天了", null);
        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "不舒服三天了", null);

        assertTrue(result.handled());
        verify(routerModel, times(1)).chat(any(ChatRequest.class));
        assertEquals(1, health.calls);
        assertEquals("身体不舒服持续三天了，想了解护理方法", health.lastContext.request().getMessage());
        assertNull(storeMap.get("router:" + SESSION_ID));
    }

    @Test
    void legacy_router_pending_receives_clear_new_question_and_routes_normally() {
        seedState("router", JSONUtil.createObj().set("pending", true).set("original", "嗯那个").toString());
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.95,\"HEALTH_QA\":0.03,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}"));
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "布洛芬怎么吃？", null);

        assertTrue(result.handled());
        assertEquals(1, drug.calls);
        assertTrue(emitter.content().isEmpty(), "不应再重发“请选择一个方向”模板提示");
        assertNull(storeMap.get("router:" + SESSION_ID));
    }

    @Test
    void clarify_exit_keyword_passes_with_safety_and_background() {
        seedState("router", JSONUtil.createObj().set("type", "router").set("pending", true)
                .set("utterances", List.of("三天了", "嗓子疼")).set("askedQuestions", List.of("哪里不舒服？"))
                .set("lastQuestion", "哪里不舒服？").toString());
        ChatWorkflowDispatcher d = dispatcherWithHandlers(handledHandler(ChatIntent.HEALTH_QA));

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "别问了直接回答", null);

        assertFalse(result.handled());
        assertNull(storeMap.get("router:" + SESSION_ID));
        assertFalse(result.extraSystemMessages().isEmpty());
        String sys = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sys.contains("嗓子疼"));
        assertTrue(sys.contains("不得编造"));
        verify(routerModel, never()).chat(any(ChatRequest.class));
    }

    @Test
    void classify_timeout_with_drug_keywords_routes_to_drug_guard_handler() {
        when(routerModel.chat(any(ChatRequest.class))).thenThrow(new RuntimeException("read timeout"));
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "阿莫西林一次吃几粒？", null);

        assertEquals(1, drug.calls, "超时但命中剂量词应直接走纯 MySQL 药品护栏板块");
        assertNotNull(result);
        verify(traceService).llm(eq("user_1"), eq(SESSION_ID), anyString(), anyLong(), eq(0L), eq(false), contains("read timeout"));
        verify(traceService, atLeastOnce()).event(eq("user_1"), eq(SESSION_ID), anyString(),
                eq("ROUTE_FALLBACK"), eq("CLASSIFY_EXCEPTION"), anyString());
    }

    @Test
    void classify_exception_non_drug_returns_guarded_pass_not_naked_pass() {
        when(routerModel.chat(any(ChatRequest.class))).thenThrow(new RuntimeException("HTTP 503"));
        ChatWorkflowDispatcher d = dispatcherWithHandlers();

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "今天心情有点闷", null);

        assertFalse(result.handled());
        assertFalse(result.extraSystemMessages().isEmpty(), "异常降级放行必须携带安全 system 约束");
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("不得编造"));
        verify(traceService).intent(eq("user_1"), eq(SESSION_ID), anyString(), eq(false), anyLong(), any());
        verify(traceService, atLeastOnce()).event(eq("user_1"), eq(SESSION_ID), anyString(),
                eq("ROUTE_TRACE"), anyString(), anyString());
    }

    @Test
    void markdown_fence_and_trailing_braces_do_not_break_json_parsing() {
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "```json\n{\"intents\":[\"CHITCHAT\"],\"scores\":{\"CHITCHAT\":0.96,\"HEALTH_QA\":0.02,\"DRUG_CONSULT\":0.01,\"REMINDER_SETUP\":0.01},\"confidence\":0.96}\n```\n（注：{非医疗}）"));
        RecordingHandler chitchat = recordingHandler(ChatIntent.CHITCHAT,
                ctx -> new ChatWorkflowDispatcher.RouteResult(false, null, List.of(), null));
        ChatWorkflowDispatcher d = dispatcherWithHandlers(chitchat);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "你好呀", null);

        assertEquals(1, chitchat.calls);
        assertFalse(result.handled());
    }

    @Test
    void missing_confidence_and_scores_not_defaulted_to_08() {
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson("{\"intents\":[\"HEALTH_QA\"]}"));
        RecordingHandler health = handledHandler(ChatIntent.HEALTH_QA);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(health);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "有点迷糊", null);

        assertTrue(result.handled(), "缺失分数应按不确定处理进入追问，而不是默认 0.8 放行");
        assertEquals(0, health.calls);
        assertNotNull(storeMap.get("router:" + SESSION_ID));
    }

    @Test
    void high_self_reported_confidence_with_small_margin_triggers_clarify() {
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"HEALTH_QA\",\"DRUG_CONSULT\"],\"confidence\":0.95,\"scores\":{\"HEALTH_QA\":0.5,\"DRUG_CONSULT\":0.47,\"REMINDER_SETUP\":0.02,\"CHITCHAT\":0.01},\"clarifyQuestion\":\"是想问具体药品还是日常护理？\"}"));
        RecordingHandler health = handledHandler(ChatIntent.HEALTH_QA);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(health);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "感冒那个怎么办", null);

        assertTrue(result.handled());
        assertEquals(0, health.calls);
        assertTrue(emitter.content().contains("是想问具体药品还是日常护理？"));
    }

    @Test
    void multi_drug_and_mixed_queries_checked_against_mysql_per_drug() {
        MedicineLibrary ibuprofen = new MedicineLibrary();
        ibuprofen.setTradeName("布洛芬片");
        ibuprofen.setGenericName("布洛芬");
        ibuprofen.setDosageSummary("一次1片");
        MedicineLibrary amoxRow = new MedicineLibrary();
        amoxRow.setTradeName("阿莫西林胶囊");
        amoxRow.setGenericName("阿莫西林");

        // 模拟本地 AC 词表在句中精确命中两种药，而按单药查库时阿莫西林未收录
        when(drugQuery.extractDrugNamesInText("布洛芬和阿莫西林能一起吃吗？")).thenReturn(List.of("布洛芬", "阿莫西林"));
        when(drugQuery.searchDrugCandidates(eq("布洛芬"), anyInt())).thenReturn(List.of(ibuprofen));
        when(drugQuery.searchDrugCandidates(eq("阿莫西林"), anyInt())).thenReturn(List.of());
        when(drugQuery.formatDrugDetail(ibuprofen)).thenReturn("【用法用量】一次1片");

        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.92,\"HEALTH_QA\":0.05,\"REMINDER_SETUP\":0.02,\"CHITCHAT\":0.01}}"));
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "布洛芬和阿莫西林能一起吃吗？", null);

        assertFalse(result.handled(), "多药联合/混合咨询应走带逐药库内校验的合并上下文");
        assertEquals(0, drug.calls);
        assertFalse(result.extraSystemMessages().isEmpty());
        String sys = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sys.contains("布洛芬"));
        assertTrue(sys.contains("阿莫西林"));
        assertTrue(sys.contains("只能回答已审核录入的药品"));
        assertTrue(sys.contains("一次1片"));
    }

    @Test
    void mixed_reminder_intent_is_never_dropped() {
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\",\"REMINDER_SETUP\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.75,\"REMINDER_SETUP\":0.2,\"HEALTH_QA\":0.03,\"CHITCHAT\":0.02}}"));
        RecordingHandler reminder = handledHandler(ChatIntent.REMINDER_SETUP);
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(reminder, drug);

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "布洛芬怎么吃，顺便帮我设个提醒", null);

        assertTrue(result.handled());
        assertEquals(1, reminder.calls, "混合意图中 REMINDER_SETUP 必须进入提醒流程，不能被混合问答吞掉");
        assertEquals(0, drug.calls);
    }

    @Test
    void handler_exception_preserves_all_scene_states_and_returns_guarded_pass() {
        seedState("reminder", "{\"kind\":\"create\",\"summary\":\"待确认提醒\"}");
        seedState("health", "{\"step\":\"TOPIC\"}");
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.95,\"HEALTH_QA\":0.03,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}"));
        recordingHandler(ChatIntent.DRUG_CONSULT, ctx -> {
            throw new RuntimeException("模拟药品 handler 崩溃");
        });
        ChatWorkflowDispatcher d = dispatcherWithHandlers();

        ChatWorkflowDispatcher.RouteResult result = runDispatch(d, "布洛芬怎么吃", null);

        assertFalse(result.handled());
        assertFalse(result.extraSystemMessages().isEmpty());
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("严禁编造"));
        assertNotNull(storeMap.get("reminder:" + SESSION_ID), "handler 异常回退时不得清理其他业务待确认状态");
        assertNotNull(storeMap.get("health:" + SESSION_ID));
    }

    @Test
    void normal_handler_takeover_cleans_conflicting_scenes() {
        seedState("reminder", "{\"kind\":\"create\",\"summary\":\"旧提醒\"}");
        seedState("router", "{\"pending\":true,\"original\":\"旧兜底\"}");
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],\"scores\":{\"DRUG_CONSULT\":0.95,\"HEALTH_QA\":0.03,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}"));
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        runDispatch(d, "布洛芬怎么吃", null);

        assertNull(storeMap.get("reminder:" + SESSION_ID), "handler 正常接管后可清理其他冲突场景");
        assertNull(storeMap.get("router:" + SESSION_ID));
    }

    @Test
    void active_scene_low_confidence_short_reply_returns_to_active_scene() {
        seedState("reminder", "{\"kind\":\"create\",\"summary\":\"待确认提醒\"}");
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"CHITCHAT\"],\"scores\":{\"CHITCHAT\":0.4,\"HEALTH_QA\":0.3,\"DRUG_CONSULT\":0.2,\"REMINDER_SETUP\":0.1},\"clarifyQuestion\":\"你是想说什么？\"}"));
        RecordingHandler reminder = handledHandler(ChatIntent.REMINDER_SETUP);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(reminder);

        runDispatch(d, "嗯", null);

        assertEquals(1, reminder.calls, "业务引导进行中的低置信短回复应回原板块而非弹全局澄清");
        assertNull(storeMap.get("router:" + SESSION_ID));
    }

    @Test
    void library_id_short_deictic_message_routes_directly_with_drug_hint() {
        MedicineLibrary lib = new MedicineLibrary();
        lib.setId(99L);
        lib.setTradeName("布洛芬缓释胶囊");
        when(drugQuery.getDrugById(99L)).thenReturn(lib);
        RecordingHandler drug = handledHandler(ChatIntent.DRUG_CONSULT);
        ChatWorkflowDispatcher d = dispatcherWithHandlers(drug);

        AiChatSession session = new AiChatSession();
        session.setId(SESSION_ID);
        session.setUserId("user_1");
        session.setTitle("测试");
        AiChatSendRequest req = new AiChatSendRequest();
        req.setMessage("这个怎么吃？");
        req.setLibraryId(99L);
        ChatWorkflowDispatcher.RouteResult result = d.dispatch("user_1", session, req, emitter,
                new AtomicBoolean(false), 1, 2, null);

        assertTrue(result.handled());
        assertEquals(1, drug.calls);
        assertEquals("布洛芬缓释胶囊", drug.lastContext.drugNameHint());
        verify(routerModel, never()).chat(any(ChatRequest.class));
    }

    @Test
    void history_messages_are_not_cut_off_at_60_chars() {
        String longTail = "布洛芬可饭后服用以减少胃部不适";
        String longText = "这是一段比较长的健康说明文字，前面全是铺垫描述，真正关键的药名放在很后面的位置。"
                + "下面继续补充日常护理与注意事项等背景信息，确保关键药品名称落在前六十个字符之后，便于检验历史窗口是否按整条保留。" + longTail;
        assertTrue(longText.indexOf(longTail) > 60);
        JSONArray history = JSONUtil.createArray().put(
                JSONUtil.createObj().set("role", "assistant").set("content", longText));
        when(messageService.modelHistory(eq(SESSION_ID), anyInt())).thenReturn(history);
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(llmJson(
                "{\"intents\":[\"CHITCHAT\"],\"scores\":{\"CHITCHAT\":0.95,\"HEALTH_QA\":0.03,\"DRUG_CONSULT\":0.01,\"REMINDER_SETUP\":0.01}}"));
        recordingHandler(ChatIntent.CHITCHAT, ctx -> ChatWorkflowDispatcher.RouteResult.pass());
        ChatWorkflowDispatcher d = dispatcherWithHandlers();

        runDispatch(d, "好的", null);

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(routerModel).chat(captor.capture());
        String prompt = ((UserMessage) captor.getValue().messages().get(0)).singleText();
        assertTrue(prompt.contains(longTail), "历史中的关键药名句不应被 60 字截断");
    }

    /**
     * 测试用记录型板块处理器。
     */
    private static class RecordingHandler implements WorkflowHandler {
        /** 声明的意图 */
        private final ChatIntent intent;
        /** 自定义处理行为 */
        private final java.util.function.Function<HandlerContext, ChatWorkflowDispatcher.RouteResult> behavior;
        /** 被调用次数 */
        int calls;
        /** 最后一次收到的上下文 */
        HandlerContext lastContext;

        RecordingHandler(ChatIntent intent, java.util.function.Function<HandlerContext, ChatWorkflowDispatcher.RouteResult> behavior) {
            this.intent = intent;
            this.behavior = behavior;
        }

        @Override
        public ChatIntent intent() {
            return intent;
        }

        @Override
        public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
            calls++;
            lastContext = context;
            return behavior.apply(context);
        }
    }

    /**
     * 测试用 SSE 捕获发射器，汇总固定回复正文片段。
     */
    private static class TestEmitter implements ChatWorkflowDispatcher.WorkflowEmitter {
        /** 已发送的数据帧文本列表 */
        final List<String> dataFrames = new ArrayList<>();

        @Override
        public void sendEvent(String name, String json) {
            dataFrames.add(json);
        }

        @Override
        public void sendData(String json) {
            dataFrames.add(json);
        }

        @Override
        public void complete() {
            // 测试无需处理连接关闭
        }

        /**
         * 汇总所有 RESPONSE 片段文本。
         *
         * @return 拼接后的正文文本
         */
        String content() {
            StringBuilder sb = new StringBuilder();
            for (String frame : dataFrames) {
                try {
                    JSONObject obj = JSONUtil.parseObj(frame);
                    JSONObject v = obj.getJSONObject("v");
                    if (v == null || v.getJSONObject("response") == null) {
                        continue;
                    }
                    JSONArray frags = v.getJSONObject("response").getJSONArray("fragments");
                    for (int i = 0; i < frags.size(); i++) {
                        sb.append(frags.getJSONObject(i).getStr("content", ""));
                    }
                } catch (Exception ignore) {
                    // 非固定回复帧忽略
                }
            }
            return sb.toString();
        }
    }
}
