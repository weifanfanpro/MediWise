package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HealthQaHandler;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
import com.mediwise.agent.workflow.state.WorkflowState.DrugState;
import com.mediwise.agent.workflow.state.WorkflowState.HealthState;
import com.mediwise.agent.workflow.state.WorkflowState.ReminderState;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import com.mediwise.service.UserMedicineService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.output.TokenUsage;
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
 * AI 咨询跨模块全链路集成测试：使用真实 ChatWorkflowDispatcher 与四个真实 Handler 协同，
 * 内存状态存储与内存落库记录验证跨健康/药品/提醒/闲聊/澄清多轮旅程、SSE 事件契约与状态交接清理。
 *
 * @author mediwise
 * @date 2026/12/31
 */
class AiConsultationIntegrationTest {

    /** 固定会话主键 */
    private static final Long SESSION_ID = 900L;

    /**
     * 跨链路测试夹具：组装真实分发器、真实四板块 handler、内存状态表与内存消息表。
     */
    private static class Fixture {
        /** 模拟 Redis 的内存板块状态 */
        final Map<String, String> states = new HashMap<>();
        /** 模拟已落库问答记录（元素为 [用户文本, 助手文本]） */
        final List<String[]> persisted = new ArrayList<>();
        /** 是否模拟落库故障 */
        final AtomicBoolean failPersist = new AtomicBoolean(false);
        final WorkflowProperties props = new WorkflowProperties();
        final OpenAiChatModel routerModel = mock(OpenAiChatModel.class);
        final OpenAiChatModel reminderAgentModel = mock(OpenAiChatModel.class);
        final DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        final AgentRagChatService rag = mock(AgentRagChatService.class);
        final ReminderService reminderService = mock(ReminderService.class);
        final WorkflowTraceService traceService = mock(WorkflowTraceService.class);
        final ConversationMessageService messageService = mock(ConversationMessageService.class);
        final MedicineMapper medicineMapper = mock(MedicineMapper.class);
        final WorkflowStateStore store = new WorkflowStateStore() {
            @Override public String get(String scene, Long sessionId) { return states.get(scene + ":" + sessionId); }
            @Override public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) { states.put(scene + ":" + sessionId, stateJson); }
            @Override public void delete(String scene, Long sessionId) { states.remove(scene + ":" + sessionId); }
        };
        final MedicineLibrary demoDrug;
        final ChatWorkflowDispatcher dispatcher;
        final WorkflowHandlerSupport support;

        Fixture() {
            demoDrug = new MedicineLibrary();
            demoDrug.setId(501L);
            demoDrug.setTradeName("芬必得布洛芬缓释胶囊");
            demoDrug.setGenericName("布洛芬");
            demoDrug.setIndication("解热镇痛，用于缓解轻至中度疼痛");
            demoDrug.setDosageSummary("口服。成人一次1粒，一日2次");
            demoDrug.setContraindications("对本品过敏者禁用，孕妇及哺乳期妇女禁用");

            when(drugQuery.getDrugById(501L)).thenReturn(demoDrug);
            when(drugQuery.getDrugByName("芬必得布洛芬缓释胶囊")).thenReturn(demoDrug);
            when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenAnswer(inv -> {
                String kw = inv.getArgument(0);
                if (kw != null && (demoDrug.getTradeName().contains(kw) || "布洛芬".equals(kw))) {
                    return List.of(demoDrug);
                }
                return List.of();
            });
            when(drugQuery.extractDrugNamesInText(anyString())).thenAnswer(inv -> {
                String t = inv.getArgument(0);
                if (t != null && t.contains("布洛芬")) {
                    return List.of("布洛芬");
                }
                return List.of();
            });
            when(drugQuery.formatDrugDetail(any(MedicineLibrary.class))).thenAnswer(inv -> {
                MedicineLibrary d = inv.getArgument(0);
                return "商品名：" + d.getTradeName() + "\n用法用量：" + d.getDosageSummary() + "\n禁忌：" + d.getContraindications();
            });
            when(rag.retrieve(anyString())).thenReturn(List.of());
            when(reminderService.createPlan(anyString(), any())).thenAnswer(inv -> {
                com.mediwise.dto.request.CreateReminderPlanRequest req = inv.getArgument(1);
                ReminderResponse r = new ReminderResponse();
                r.setMedicineName("布洛芬");
                r.setTime(req.getTimes() != null && !req.getTimes().isEmpty() ? req.getTimes().get(0) : "08:00");
                r.setDoseText("1粒");
                return List.of(r);
            });
            when(messageService.modelHistory(anyLong(), anyInt())).thenAnswer(inv -> {
                JSONArray arr = JSONUtil.createArray();
                for (String[] row : persisted) {
                    arr.put(JSONUtil.createObj().set("role", "user").set("content", row[0]));
                    arr.put(JSONUtil.createObj().set("role", "assistant").set("content", row[1]));
                }
                return arr;
            });
            doAnswer(inv -> {
                if (failPersist.get()) {
                    throw new RuntimeException("simulated DB outage");
                }
                String userText = inv.getArgument(1);
                String assistantText = inv.getArgument(2);
                persisted.add(new String[]{userText, assistantText});
                return null;
            }).when(messageService).appendExchange(any(AiChatSession.class), anyString(), anyString(), any(), any());

            support = new WorkflowHandlerSupport(props, new AiProperties(), mock(RedisUtil.class),
                    mock(AiChatSessionMapper.class), messageService, mock(MedicineLibraryMapper.class));
            AgentPromptProperties promptProps = new AgentPromptProperties();
            DrugConsultHandler drugHandler = new DrugConsultHandler(drugQuery, store, support, props, traceService);
            HealthQaHandler healthHandler = new HealthQaHandler(store, support, props, traceService, rag);
            ChitchatHandler chitchatHandler = new ChitchatHandler(promptProps);
            ReminderSetupHandler reminderHandler = new ReminderSetupHandler(store, support, props, traceService,
                    promptProps, mock(UserMedicineMapper.class), mock(ReminderMapper.class), reminderService,
                    messageService, mock(UserMedicineService.class), mock(MedicineNameIndexService.class), reminderAgentModel);

            List<WorkflowHandler> handlers = new ArrayList<>();
            handlers.add(drugHandler);
            handlers.add(healthHandler);
            handlers.add(chitchatHandler);
            handlers.add(reminderHandler);
            dispatcher = new ChatWorkflowDispatcher(promptProps, store, traceService, messageService, props,
                    support, drugQuery, routerModel, handlers, medicineMapper);
        }

        RunOut send(String message) {
            return send(message, null);
        }

        RunOut send(String message, Long libraryId) {
            AiChatSession session = new AiChatSession();
            session.setId(SESSION_ID);
            session.setUserId("u_int");
            session.setTitle("跨链路测试会话");
            AiChatSendRequest req = new AiChatSendRequest();
            req.setSessionId(SESSION_ID);
            req.setMessage(message);
            req.setLibraryId(libraryId);
            CaptureEmitter emitter = new CaptureEmitter();
            ChatWorkflowDispatcher.RouteResult result = dispatcher.dispatch("u_int", session, req,
                    emitter, new AtomicBoolean(false), 1, 2, null);
            return new RunOut(result, emitter);
        }

        void routerReply(String json) {
            when(routerModel.chat(any(ChatRequest.class)))
                    .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from(json))
                            .tokenUsage(new TokenUsage(30, 20, 50)).build());
        }

        void reminderAgentReply(String text) {
            when(reminderAgentModel.chat(any(ChatRequest.class)))
                    .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from(text))
                            .tokenUsage(new TokenUsage(50, 20, 70)).build());
        }

        String allStatesText() {
            return String.join("\n", states.values());
        }
    }

    /** 单次运行结果 */
    private record RunOut(ChatWorkflowDispatcher.RouteResult result, CaptureEmitter emitter) {}

    /**
     * 捕获 SSE 事件与正文文本的发射器；模拟 Spring SseEmitter complete 后将 cancelled 置位的语义。
     */
    private static class CaptureEmitter implements ChatWorkflowDispatcher.WorkflowEmitter {
        final List<String> eventNames = new ArrayList<>();
        final List<String> eventPayloads = new ArrayList<>();
        final StringBuilder text = new StringBuilder();
        int completeCount = 0;

        @Override
        public void sendEvent(String name, String json) {
            eventNames.add(name);
            eventPayloads.add(json);
        }

        @Override
        public void sendData(String json) {
            try {
                JSONObject v = JSONUtil.parseObj(json).getJSONObject("v");
                if (v != null && v.getJSONObject("response") != null) {
                    JSONArray fr = v.getJSONObject("response").getJSONArray("fragments");
                    for (int i = 0; i < fr.size(); i++) {
                        text.append(fr.getJSONObject(i).getStr("content", ""));
                    }
                }
            } catch (Exception ignore) {
                // 非初始化帧忽略
            }
        }

        @Override
        public void complete() {
            completeCount++;
        }

        String allNamedPayloadText() {
            return String.join("\n", eventPayloads);
        }
    }

    @Test
    void clarify_then_new_specific_question_exits_loop_and_lands_in_drug_track() {
        Fixture f = new Fixture();
        // 第 1 轮模糊表达「三天了」：模型单次调用给出定制追问与候选按钮
        f.routerReply("{\"intents\":[\"HEALTH_QA\",\"DRUG_CONSULT\"],\"drugNames\":[],"
                + "\"scores\":{\"HEALTH_QA\":0.4,\"DRUG_CONSULT\":0.35,\"REMINDER_SETUP\":0.2,\"CHITCHAT\":0.05},"
                + "\"confidence\":0.4,\"clarifyQuestion\":\"“三天了”信息有点少，是身体不舒服三天了，还是吃药三天了？\","
                + "\"candidates\":[{\"label\":\"不舒服三天了\",\"query\":\"身体不舒服持续三天了\",\"intent\":\"HEALTH_QA\"}]}");

        RunOut r1 = f.send("三天了");
        assertTrue(r1.result().handled());
        assertTrue(r1.emitter().text.toString().contains("信息有点少"), "应下发模型生成的定制追问");
        assertTrue(r1.emitter().eventNames.contains("quick_reply"), "澄清追问应附带候选快捷按钮");
        assertTrue(JSONUtil.parseObj(f.states.get("router:" + SESSION_ID)).getBool("pending"));
        assertEquals(1, f.persisted.size(), "澄清固定回复只落库一次");
        verify(f.routerModel, times(1)).chat(any(ChatRequest.class));

        // 第 2 轮用户不点按钮，直接打字明确问药：应跳出澄清循环直达药品轨道并清除 router 状态
        f.routerReply("{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],"
                + "\"scores\":{\"DRUG_CONSULT\":0.96,\"HEALTH_QA\":0.02,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}");
        RunOut r2 = f.send("布洛芬怎么吃");

        assertFalse(f.states.containsKey("router:" + SESSION_ID), "明确意图达成后必须清除 router 澄清状态");
        assertFalse(r2.emitter().text.toString().contains("请选择一个最接近的方向"), "绝不能再发固定方向选择死循环文案");
        assertEquals(1, f.persisted.size() - 1, "第 2 轮问答同样只落库一次，无双写");
        verify(f.routerModel, times(2)).chat(any(ChatRequest.class));
    }

    @Test
    void health_followup_reminder_button_hands_off_topic_without_router_llm() {
        Fixture f = new Fixture();
        f.routerReply("{\"intents\":[\"HEALTH_QA\"],\"drugNames\":[],"
                + "\"scores\":{\"HEALTH_QA\":0.95,\"DRUG_CONSULT\":0.02,\"REMINDER_SETUP\":0.02,\"CHITCHAT\":0.01}}");

        RunOut r1 = f.send("失眠三个月怎么调理");
        assertFalse(r1.result().handled(), "健康作答交主模型流式输出");
        assertTrue(r1.result().skipVectorRag(), "健康 handler 已自检索，外层应跳过重复向量检索");
        HealthState hs1 = HealthState.from(f.states.get("health:" + SESSION_ID));
        assertEquals("FOLLOWUP", hs1.step);
        assertTrue(hs1.duration.contains("三个月"));

        // 模拟主模型流正常完成触发 afterFinish：下发健康追问卡片
        r1.result().afterFinish().run();
        assertTrue(r1.emitter().allNamedPayloadText().contains("帮我设置用药提醒"));

        // 第 2 轮点「帮我设置用药提醒」按钮：0 次分诊 LLM 直达提醒，且携带失眠主题交接背景
        f.reminderAgentReply("请问您想为哪种助眠或调理药品设置提醒呢？");
        RunOut r2 = f.send("帮我设置用药提醒");

        verify(f.routerModel, times(1)).chat(any(ChatRequest.class));
        assertTrue(r2.result().handled(), "提醒 handler 应完整接管本轮");
        ArgumentCaptor<ChatRequest> reqCaptor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(f.reminderAgentModel, atLeastOnce()).chat(reqCaptor.capture());
        String reqDump = reqCaptor.getValue().messages().toString();
        assertTrue(reqDump.contains("失眠"), "提醒 Agent 系统上下文应携带刚讨论的健康主题：失眠");
        assertFalse(f.states.containsKey("health:" + SESSION_ID), "提醒接管成功后清理健康引导状态");
        assertTrue(f.persisted.get(f.persisted.size() - 1)[1].contains("药"), "提醒追问正文正常落库");
    }

    @Test
    void drug_entry_confirm_field_buttons_and_reminder_hint_handoff_work_end_to_end() {
        Fixture f = new Fixture();
        f.routerReply("{\"intents\":[\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],"
                + "\"scores\":{\"DRUG_CONSULT\":0.96,\"HEALTH_QA\":0.02,\"REMINDER_SETUP\":0.01,\"CHITCHAT\":0.01}}");

        // 第 1 轮从药品详情页带 libraryId 问用法用量：精确库记录直答出模板，进入 CONFIRMED
        RunOut r1 = f.send("这个药怎么吃", 501L);
        assertTrue(r1.result().handled(), "库内资料齐全的单字段问题应走固定模板直接作答");
        assertTrue(r1.emitter().text.toString().contains("成人一次1粒"), "用法用量模板逐字引用库内说明书");
        assertTrue(r1.emitter().eventNames.contains("drug_card"), "应实时下发药品卡片");
        DrugState ds = DrugState.from(f.states.get(DrugConsultHandler.SCENE + ":" + SESSION_ID));
        assertEquals("CONFIRMED", ds.step);

        // 第 2 轮点「禁忌与注意事项」按钮：0 次分诊 LLM 直达药品禁忌模板
        clearInvocations(f.routerModel);
        RunOut r2 = f.send("禁忌与注意事项");
        assertTrue(r2.result().handled());
        assertTrue(r2.emitter().text.toString().contains("对本品过敏者禁用"));
        verify(f.routerModel, never()).chat(any(ChatRequest.class));

        // 第 3 轮点「设置用药提醒」按钮：0 次分诊进提醒，且 drugNameHint 作为药名参考传给提醒 Agent
        f.reminderAgentReply("请问每天几点服用呢？");
        RunOut r3 = f.send("设置用药提醒");
        assertTrue(r3.result().handled());
        verify(f.routerModel, never()).chat(any(ChatRequest.class));
        ArgumentCaptor<ChatRequest> reqCaptor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(f.reminderAgentModel, atLeastOnce()).chat(reqCaptor.capture());
        assertTrue(reqCaptor.getValue().messages().toString().contains("布洛芬"),
                "提醒 Agent 上下文应包含关联药名提示布洛芬，避免用户重复报名字");
    }

    @Test
    void reminder_confirm_button_executes_once_emits_alarm_sync_and_survives_db_outage() {
        Fixture f = new Fixture();
        JSONObject reqJson = JSONUtil.createObj()
                .set("medicineName", "布洛芬").set("times", JSONUtil.createArray().put("08:00").put("20:00"))
                .set("frequency", 2).set("repeatMode", "daily");
        ReminderState pending = new ReminderState("create", "布洛芬 每天 08:00、20:00", reqJson, null);
        f.states.put(ReminderSetupHandler.SCENE + ":" + SESSION_ID, pending.serialize());

        RunOut ok = f.send("确认创建提醒");
        assertTrue(ok.result().handled());
        assertTrue(ok.emitter().eventNames.contains("reminder_changed"), "创建成功必须发 reminder_changed 供 App 挂闹钟");
        assertTrue(ok.emitter().text.toString().contains("提醒创建成功"));
        assertFalse(f.states.containsKey(ReminderSetupHandler.SCENE + ":" + SESSION_ID));
        verify(f.reminderService, times(1)).createPlan(eq("u_int"), any());
        verify(f.routerModel, never()).chat(any(ChatRequest.class));
        assertEquals(1, f.persisted.size(), "确认创建固定回复只落库一次");

        // 落库模拟 DB 故障：SSE 已完成，绝不能抛异常触发上层重跑主模型流或二次发帧
        f.states.put(ReminderSetupHandler.SCENE + ":" + SESSION_ID,
                new ReminderState("create", pending.summary, reqJson, null).serialize());
        f.failPersist.set(true);
        RunOut dbDown = f.send("确认创建提醒");
        assertTrue(dbDown.result().handled(), "固定回复落库失败仍应保持 handled=true，不触发二次主模型流");
        assertEquals(1, dbDown.emitter().completeCount, "SSE 只关闭一次");
        assertEquals(1, f.persisted.size(), "落库失败不产生脏的重复落库记录");
    }

    @Test
    void mixed_reminder_keeps_drug_context_and_mixed_query_clears_stale_states() {
        Fixture f = new Fixture();
        f.reminderAgentReply("好的，先帮您核对用药提醒信息。");
        f.routerReply("{\"intents\":[\"REMINDER_SETUP\",\"DRUG_CONSULT\"],\"drugNames\":[\"布洛芬\"],"
                + "\"scores\":{\"REMINDER_SETUP\":0.85,\"DRUG_CONSULT\":0.1,\"HEALTH_QA\":0.03,\"CHITCHAT\":0.02}}");

        RunOut r1 = f.send("布洛芬怎么吃，顺便帮我设个提醒");
        assertTrue(r1.result().handled(), "含提醒混合意图优先进入提醒设置");
        ArgumentCaptor<ChatRequest> reqCaptor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(f.reminderAgentModel, atLeastOnce()).chat(reqCaptor.capture());
        String dump = reqCaptor.getValue().messages().toString();
        assertTrue(dump.contains("原话还包含药品/健康咨询诉求"), "提醒 Agent 必须感知用户同句还问了药品问题，不静默吞掉");

        // MIXED_QUERY：预置健康表单状态，多药混合交主链路作答前应清理旧表单残留
        f.states.put("health:" + SESSION_ID, new HealthState("TOPIC", "失眠", "").serialize());
        f.routerReply("{\"intents\":[\"DRUG_CONSULT\",\"HEALTH_QA\"],\"drugNames\":[\"布洛芬\",\"阿莫西林\"],"
                + "\"scores\":{\"DRUG_CONSULT\":0.72,\"HEALTH_QA\":0.2,\"REMINDER_SETUP\":0.05,\"CHITCHAT\":0.03}}");
        RunOut r2 = f.send("布洛芬和阿莫西林能一起吃吗");
        assertFalse(r2.result().handled());
        assertEquals(Boolean.TRUE, r2.result().disableWebSearch(), "混合药品问题禁止外部网页摘要覆盖说明书");
        assertEquals(0.2, r2.result().temperatureOverride());
        assertFalse(f.states.containsKey("health:" + SESSION_ID), "混合直达主链路前须清理旧健康表单状态");
        assertTrue(r2.result().extraSystemMessages().stream().anyMatch(m -> m.getStr("content", "").contains("阿莫西林")));
    }

    @Test
    void router_timeout_on_unlisted_drug_never_bare_pass_and_chitchat_skips_rag() {
        Fixture f = new Fixture();
        // 分诊超时且阿莫西林不在审核库：必须走药品护栏拦截或带药品安全 system 约束，绝不裸 PASS
        when(f.routerModel.chat(any(ChatRequest.class))).thenThrow(new RuntimeException("router timeout"));
        RunOut r1 = f.send("阿莫西林一次吃几粒");
        if (!r1.result().handled()) {
            assertFalse(r1.result().extraSystemMessages().isEmpty(), "分诊异常回退主模型必须携带用药安全约束");
            assertTrue(r1.result().extraSystemMessages().stream()
                    .anyMatch(m -> m.getStr("content", "").contains("剂量")));
        } else {
            assertFalse(r1.emitter().text.toString().isBlank(), "药品护栏固定拦截回复必须有明确正文");
        }

        // 闲聊正常分类：skipVectorRag=true 跳过向量知识库，且保留非药品轨道主链路作答
        Fixture f2 = new Fixture();
        f2.routerReply("{\"intents\":[\"CHITCHAT\"],\"drugNames\":[],"
                + "\"scores\":{\"CHITCHAT\":0.97,\"HEALTH_QA\":0.01,\"DRUG_CONSULT\":0.01,\"REMINDER_SETUP\":0.01}}");
        RunOut c = f2.send("你好呀，今天心情不错");
        assertFalse(c.result().handled());
        assertTrue(c.result().skipVectorRag(), "闲聊必须跳过向量 RAG 检索");
        assertFalse(c.result().extraSystemMessages().isEmpty(), "闲聊应附带运行时闲聊人设 system 提示");
        assertEquals(0, f2.persisted.size(), "交主模型作答的 PASS 不在分发阶段提前落库");
    }

}
