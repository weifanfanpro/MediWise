package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.WorkflowHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.entity.MedicineNameIndex;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.MedicineNameIndexMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 药品咨询链路改造专项测试：精确直答、已确认药品跨轮记忆与字段模板、序号消歧与失败重问、
 * AC 词表最长匹配、内存索引缓存与增量同步、资料完整度保护及 CHITCHAT 药品安全 rail。
 *
 * @author mediwise
 * @date 2026/12/31
 */
class DrugConsultChainTest {

    /** 会话固定 ID */
    private static final Long SESSION_ID = 88L;

    /**
     * 构造信息完整的示例药品记录。
     *
     * @param id       主键
     * @param trade    商品名
     * @param generic  通用名
     * @param dose     用法用量摘要
     * @return 药品库记录
     */
    private MedicineLibrary fullDrug(long id, String trade, String generic, String dose) {
        MedicineLibrary d = new MedicineLibrary();
        d.setId(id);
        d.setTradeName(trade);
        d.setGenericName(generic);
        d.setIndication("解热镇痛");
        d.setDosageSummary(dose);
        d.setContraindications("对本品过敏者禁用");
        return d;
    }

    /**
     * 真实 HandlerSupport（内部 Redis/Mapper 用 Mock）与内存状态存储组合。
     */
    private static class Fixture {
        /** 内存状态存储 */
        final Map<String, String> states = new HashMap<>();
        /** 模拟会话消息服务，用于捕获落库的卡片与正文 */
        final ConversationMessageService messageService = mock(ConversationMessageService.class);
        final WorkflowProperties props = new WorkflowProperties();
        final DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        final WorkflowTraceService trace = mock(WorkflowTraceService.class);
        final WorkflowStateStore store = new WorkflowStateStore() {
            @Override
            public String get(String scene, Long sessionId) {
                return states.get(scene + ":" + sessionId);
            }

            @Override
            public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) {
                states.put(scene + ":" + sessionId, stateJson);
            }

            @Override
            public void delete(String scene, Long sessionId) {
                states.remove(scene + ":" + sessionId);
            }
        };
        final WorkflowHandlerSupport support = new WorkflowHandlerSupport(props, new AiProperties(),
                mock(RedisUtil.class), mock(AiChatSessionMapper.class), messageService, mock(MedicineLibraryMapper.class));
        final DrugConsultHandler handler = new DrugConsultHandler(drugQuery, store, support, props, trace);

        /**
         * 执行一次 handler 调用。
         *
         * @param message     用户消息
         * @param drugHint    药名提示（可空）
         * @param libraryId   入口 libraryId（可空）
         * @return 结果与捕获发射器封装
         */
        RunOut run(String message, String drugHint, Long libraryId) {
            AiChatSession session = new AiChatSession();
            session.setId(SESSION_ID);
            session.setUserId("u1");
            session.setTitle("测试");
            AiChatSendRequest req = new AiChatSendRequest();
            req.setMessage(message);
            req.setLibraryId(libraryId);
            Emit emitter = new Emit();
            HandlerContext ctx = HandlerContext.builder()
                    .userId("u1").session(session).request(req).emitter(emitter)
                    .cancelled(new AtomicBoolean(false)).reqMsgId(1).respMsgId(2)
                    .rateKey("rate").rateCountBefore(null).drugNameHint(drugHint).build();
            ChatWorkflowDispatcher.RouteResult r = handler.handle(ctx);
            return new RunOut(r, emitter);
        }
    }

    /** 单次运行返回封装 */
    private record RunOut(ChatWorkflowDispatcher.RouteResult result, Emit emitter) {
    }

    /** 捕获 SSE 事件的发射器 */
    private static class Emit implements ChatWorkflowDispatcher.WorkflowEmitter {
        final List<String> events = new ArrayList<>();

        @Override
        public void sendEvent(String name, String json) {
            events.add(name + ":" + json);
        }

        @Override
        public void sendData(String json) {
            events.add(json);
        }

        @Override
        public void complete() {
            // 测试忽略
        }

        /**
         * 是否发送过指定命名事件。
         *
         * @param name 事件名
         * @return 存在返回 true
         */
        boolean has(String name) {
            return events.stream().anyMatch(e -> e.startsWith(name + ":"));
        }

        /**
         * 汇总 RESPONSE 正文片段。
         *
         * @return 拼接正文
         */
        String text() {
            StringBuilder sb = new StringBuilder();
            for (String e : events) {
                int idx = e.indexOf('{');
                if (idx < 0) continue;
                try {
                    JSONObject obj = JSONUtil.parseObj(e.substring(idx));
                    JSONObject v = obj.getJSONObject("v");
                    if (v == null || v.getJSONObject("response") == null) continue;
                    JSONArray fr = v.getJSONObject("response").getJSONArray("fragments");
                    for (int i = 0; i < fr.size(); i++) {
                        sb.append(fr.getJSONObject(i).getStr("content", ""));
                    }
                } catch (Exception ignore) {
                    // 忽略非正文帧
                }
            }
            return sb.toString();
        }
    }

    @Test
    void exact_trade_name_bypasses_confirmation_and_template_quotes_mysql_verbatim() {
        Fixture f = new Fixture();
        MedicineLibrary ibu = fullDrug(1L, "布洛芬缓释胶囊", "布洛芬", "口服，一次1粒，一日2次");
        when(f.drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of(ibu));

        RunOut out = f.run("布洛芬缓释胶囊怎么吃", "布洛芬缓释胶囊", null);

        assertTrue(out.result().handled(), "完整商品名精确命中应直接回答，不再弹确认卡");
        assertTrue(out.emitter().text().contains("一次1粒，一日2次"), "模板直答应逐字引用说明书剂量");
        assertTrue(out.emitter().text().contains("摘自平台药品库说明书"));
        assertTrue(out.emitter().has("quick_reply"));
        assertTrue(out.emitter().has("drug_card"));
        // 验证卡片随固定回复一并持久化到 message_interactions（非仅实时展示）
        verify(f.messageService).appendExchange(any(AiChatSession.class), eq("布洛芬缓释胶囊怎么吃"),
                contains("一次1粒，一日2次"), argThat(card -> card != null && "布洛芬缓释胶囊".equals(card.getStr("name"))), any());
        assertTrue(JSONUtil.parseObj(f.states.get("drug:" + SESSION_ID)).getStr("step").equals("CONFIRMED"));
    }

    @Test
    void generic_name_still_confirms_when_multiple_dosage_forms_exist() {
        Fixture f = new Fixture();
        MedicineLibrary a = fullDrug(1L, "布洛芬片", "布洛芬", "一次1片");
        MedicineLibrary b = fullDrug(2L, "布洛芬缓释胶囊", "布洛芬", "一次1粒");
        when(f.drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of(a, b));

        RunOut out = f.run("布洛芬怎么吃", "布洛芬", null);

        assertTrue(out.result().handled());
        assertTrue(out.emitter().has("quick_reply"), "通用名对应多个剂型时仍应请用户确认具体药");
        assertTrue(out.emitter().text().contains("哪一个"));
    }

    @Test
    void confirmed_state_followup_never_reasks_candidate_and_open_answer_disables_websearch() {
        Fixture f = new Fixture();
        MedicineLibrary ibu = fullDrug(10L, "布洛芬缓释胶囊", "布洛芬", "一次1粒");
        // 第一轮：先确认候选药品
        when(f.drugQuery.getDrugByName("布洛芬缓释胶囊")).thenReturn(ibu);
        when(f.drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of(ibu));
        f.states.put("drug:" + SESSION_ID, JSONUtil.createObj().set("query", "布洛芬怎么吃")
                .set("candidates", List.of("布洛芬缓释胶囊")).toString());
        f.run("布洛芬缓释胶囊", null, null);
        assertTrue(f.states.containsKey("drug:" + SESSION_ID));

        // 第二轮：CONFIRMED 态追问禁忌字段，直接模板回答且重新按主键读库
        when(f.drugQuery.getDrugById(10L)).thenReturn(ibu);
        clearInvocations(f.drugQuery);

        RunOut followUp = f.run("禁忌与注意事项", null, null);

        assertTrue(followUp.result().handled());
        assertTrue(followUp.emitter().text().contains("对本品过敏者禁用"));
        assertFalse(followUp.emitter().text().contains("你想了解的是哪一个"), "已确认药品后追问绝不再弹候选确认");
        verify(f.drugQuery).getDrugById(10L);
        verify(f.drugQuery, never()).searchDrugCandidates(anyString(), anyInt());

        // 第三轮：开放问题（孕妇用药）交主模型，且强制关闭联网搜索、低温度、跳过向量 RAG
        RunOut open = f.run("孕妇能服用吗", "布洛芬", null);
        assertFalse(open.result().handled());
        assertTrue(Boolean.TRUE.equals(open.result().disableWebSearch()));
        assertEquals(0.2, open.result().temperatureOverride());
        assertTrue(open.result().skipVectorRag());
        assertTrue(open.result().extraSystemMessages().get(0).getStr("content").contains("不得编造"));
    }

    @Test
    void ordinal_selection_second_candidate_confirms_expected_drug() {
        Fixture f = new Fixture();
        MedicineLibrary second = fullDrug(2L, "布洛芬缓释胶囊", "布洛芬", "一次1粒");
        f.states.put("drug:" + SESSION_ID, new com.mediwise.agent.workflow.state.WorkflowState.DrugState(
                "头痛怎么办", List.of("布洛芬片", "布洛芬缓释胶囊")).serialize());
        when(f.drugQuery.getDrugByName("布洛芬缓释胶囊")).thenReturn(second);

        RunOut out = f.run("第2个", null, null);

        assertFalse(out.result().handled(), "点选确认的是开放问题且不含字段模板词时交主模型作答");
        assertEquals("布洛芬缓释胶囊", out.result().drugNameHint());
        assertNotNull(out.result().drugCard());
        verify(f.drugQuery).getDrugByName("布洛芬缓释胶囊");
    }

    @Test
    void unmatched_short_reply_reasks_candidates_without_losing_state() {
        Fixture f = new Fixture();
        f.states.put("drug:" + SESSION_ID, new com.mediwise.agent.workflow.state.WorkflowState.DrugState(
                "感冒吃什么", List.of("布洛芬片", "感冒灵颗粒")).serialize());

        RunOut out = f.run("啥意思", null, null);

        assertTrue(out.result().handled());
        assertNotNull(f.states.get("drug:" + SESSION_ID), "候选阶段模糊回应不应删除候选状态");
        assertTrue(out.emitter().text().contains("布洛芬片") && out.emitter().text().contains("序号"));
        assertFalse(out.emitter().text().contains("请问你想咨询哪一种药品？"));
    }

    @Test
    void incomplete_label_fields_stop_before_llm_generation() {
        Fixture f = new Fixture();
        MedicineLibrary empty = new MedicineLibrary();
        empty.setId(9L);
        empty.setTradeName("残缺药胶囊");
        when(f.drugQuery.getDrugByName("残缺药胶囊")).thenReturn(empty);
        f.states.put("drug:" + SESSION_ID, new com.mediwise.agent.workflow.state.WorkflowState.DrugState(
                "这个怎么吃", List.of("残缺药胶囊")).serialize());

        RunOut out = f.run("残缺药胶囊", null, null);

        assertTrue(out.result().handled(), "核心说明书字段全空时禁止交主模型自由发挥");
        assertTrue(out.emitter().text().contains("暂未完善"));
        verify(f.drugQuery, never()).formatDrugDetail(any());
    }

    @Test
    void ac_index_longest_match_and_memory_snapshot_incremental_updates() {
        MedicineNameIndexMapper indexMapper = mock(MedicineNameIndexMapper.class);
        MedicineLibraryMapper libraryMapper = mock(MedicineLibraryMapper.class);
        MedicineLibrary ibuTrade = fullDrug(1L, "布洛芬缓释胶囊", "布洛芬", "一次1粒");
        MedicineLibrary amox = fullDrug(2L, "阿莫西林胶囊", "阿莫西林", "一次2粒");
        when(libraryMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(ibuTrade, amox));
        when(libraryMapper.selectBatchIds(anyCollection())).thenReturn(List.of(ibuTrade));
        MedicineNameIndexService service = new MedicineNameIndexService(indexMapper, libraryMapper);
        service.rebuildAll();
        clearInvocations(indexMapper, libraryMapper);

        List<String> entities = service.extractEntitiesInText("布洛芬缓释胶囊和阿莫西林胶囊能一起吃吗");
        assertEquals(List.of("布洛芬缓释胶囊", "阿莫西林胶囊"), entities,
                "重叠词应取最长匹配，不能把布洛芬缓释胶囊又拆出一个布洛芬");

        List<MedicineLibrary> hits = service.search("布洛芬缓释胶囊", 5);
        assertFalse(hits.isEmpty());
        verify(indexMapper, never()).selectList(any());
        verify(libraryMapper, never()).selectList(any(LambdaQueryWrapper.class));

        // 运行期新增药品无需重启立即入索引；删除后同样立即消失
        MedicineLibrary newDrug = fullDrug(3L, "头孢克肟胶囊", "头孢克肟", "一次100mg");
        service.upsertLibraryIndex(newDrug);
        assertTrue(service.extractEntitiesInText("我要吃头孢克肟").contains("头孢克肟"));

        service.removeLibraryIndex(3L);
        assertFalse(service.extractEntitiesInText("我要吃头孢克肟").stream().anyMatch(e -> e.startsWith("头孢克肟")));
    }

    @Test
    void medicine_library_crud_triggers_index_sync() {
        MedicineLibraryMapper libraryMapper = mock(MedicineLibraryMapper.class);
        MedicineNameIndexService indexService = mock(MedicineNameIndexService.class);
        com.mediwise.service.impl.MedicineLibraryServiceImpl service =
                new com.mediwise.service.impl.MedicineLibraryServiceImpl(libraryMapper, indexService);
        MedicineLibrary body = fullDrug(0L, "测试新药", "测试通用", "一日一次");
        body.setId(null);
        body.setApprovalNumber("国药准字H20000001");

        service.save(body);
        verify(indexService).upsertLibraryIndex(body);

        service.delete(55L);
        verify(indexService).removeLibraryIndex(55L);
    }

    @Test
    void chitchat_drug_question_gets_independent_safety_rail() {
        OpenAiChatModel routerModel = mock(OpenAiChatModel.class);
        when(routerModel.chat(any(ChatRequest.class))).thenReturn(ChatResponse.builder().aiMessage(AiMessage.from(
                "{\"intents\":[\"CHITCHAT\"],\"drugNames\":[\"阿莫西林\"],\"scores\":{\"CHITCHAT\":0.9,\"HEALTH_QA\":0.05,\"DRUG_CONSULT\":0.03,\"REMINDER_SETUP\":0.02}}"
        )).build());
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        when(drugQuery.getDrugByName("阿莫西林")).thenReturn(null);
        WorkflowStateStore store = mock(WorkflowStateStore.class);

        AgentPromptProperties prompts = new AgentPromptProperties();
        WorkflowProperties props = new WorkflowProperties();
        WorkflowHandlerSupport support = new WorkflowHandlerSupport(props, new AiProperties(),
                mock(RedisUtil.class), mock(AiChatSessionMapper.class), mock(ConversationMessageService.class),
                mock(MedicineLibraryMapper.class));
        List<WorkflowHandler> handlers = List.of(new ChitchatHandler(prompts));

        ChatWorkflowDispatcher d = new ChatWorkflowDispatcher(prompts, store, mock(WorkflowTraceService.class),
                mock(ConversationMessageService.class), props, support, drugQuery, routerModel, handlers,
                mock(MedicineMapper.class));

        AiChatSession session = new AiChatSession();
        session.setId(SESSION_ID);
        AiChatSendRequest req = new AiChatSendRequest();
        req.setMessage("阿莫西林一次吃几片搞笑一下");
        ChatWorkflowDispatcher.RouteResult r = d.dispatch("u1", session, req,
                new Emit(), new AtomicBoolean(false), 1, 2, null);

        assertFalse(r.handled());
        boolean hasRail = r.extraSystemMessages().stream()
                .anyMatch(m -> m.getStr("content", "").contains("药品安全护栏")
                        && m.getStr("content").contains("严禁编造"));
        assertTrue(hasRail, "分错到闲聊但含药品的放行必须挂上独立药品安全护栏");
    }
}
