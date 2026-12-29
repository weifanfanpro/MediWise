package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.HealthQaHandler;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 工作流固定回归用例：问候 / 未收录药 / 候选确认 / 健康引导 / 提醒确认。
 * <p>全部使用 Mock，不依赖 DeepSeek、Qdrant、MySQL、Redis。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
class WorkflowRegressionTest {

    static class CapturingEmitter implements ChatWorkflowDispatcher.WorkflowEmitter {
        final List<String[]> events = new ArrayList<>();
        boolean completed;

        @Override
        public void sendEvent(String name, String json) {
            events.add(new String[]{name, json});
        }

        @Override
        public void sendData(String json) {
            events.add(new String[]{"data", json});
        }

        @Override
        public void complete() {
            completed = true;
        }

        String content() {
            StringBuilder sb = new StringBuilder();
            for (String[] e : events) {
                if (!"data".equals(e[0])) continue;
                JSONObject obj = JSONUtil.parseObj(e[1]);
                if (!(obj.get("v") instanceof JSONObject v)) continue;
                JSONObject resp = v.getJSONObject("response");
                if (resp != null) {
                    JSONArray frags = resp.getJSONArray("fragments");
                    for (int i = 0; i < frags.size(); i++) {
                        JSONObject f = frags.getJSONObject(i);
                        if ("RESPONSE".equals(f.getStr("type"))) sb.append(f.getStr("content", ""));
                    }
                }
            }
            return sb.toString();
        }

        boolean hasEvent(String name) {
            return events.stream().anyMatch(e -> name.equals(e[0]));
        }
    }

    private HandlerContext context(String message) {
        return context(message, "");
    }

    private HandlerContext context(String message, String drugNameHint) {
        AiChatSession session = new AiChatSession();
        session.setId(1L);
        session.setUserId("app_test");
        session.setTitle("测试会话");
        session.setMessages("[]");
        AiChatSendRequest req = new AiChatSendRequest();
        req.setMessage(message);
        return HandlerContext.builder()
                .userId("app_test")
                .session(session)
                .request(req)
                .emitter(new CapturingEmitter())
                .cancelled(new AtomicBoolean(false))
                .reqMsgId(1)
                .respMsgId(2)
                .rateKey("ai:rate:app_test")
                .rateCountBefore(null)
                .drugNameHint(drugNameHint)
                .build();
    }

    private WorkflowHandlerSupport support() {
        RedisUtil redisUtil = mock(RedisUtil.class);
        AiChatSessionMapper sessionMapper = mock(AiChatSessionMapper.class);
        return new WorkflowHandlerSupport(new WorkflowProperties(), new AiProperties(), redisUtil, sessionMapper,
                mock(ConversationMessageService.class), mock(com.mediwise.mapper.MedicineLibraryMapper.class));
    }

    @Test
    void chitchat_is_not_rejected() {
        ChitchatHandler handler = new ChitchatHandler(new AgentPromptProperties());
        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("你好"));
        assertFalse(result.handled());
        assertEquals(1, result.extraSystemMessages().size());
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("不需要拒答"));
    }

    @Test
    void unlisted_drug_returns_safety_reply() {
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of());
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(anyString(), anyLong())).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("阿莫西林胶囊怎么吃", "阿莫西林胶囊");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.content().contains("只能回答系统中已审核录入的药品"));
        assertFalse(emitter.hasEvent("drug_card"));
    }

    @Test
    void drug_candidate_confirmation_emits_card_and_returns_pass() {
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("drug"), anyLong())).thenReturn(
                JSONUtil.createObj().set("query", "感冒灵怎么吃")
                        .set("candidates", List.of("999复方感冒灵颗粒")).toString());
        MedicineLibrary lib = new MedicineLibrary();
        lib.setId(100L);
        lib.setTradeName("999复方感冒灵颗粒");
        lib.setGenericName("复方感冒灵颗粒");
        lib.setIndication("感冒");
        lib.setDosageSummary("一次1袋，一日3次");
        when(drugQuery.getDrugByName("999复方感冒灵颗粒")).thenReturn(lib);
        when(drugQuery.formatDrugDetail(lib)).thenReturn("【商品名称】999复方感冒灵颗粒\n【适应症】感冒\n【用法用量】一次1袋，一日3次");
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("999复方感冒灵颗粒");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        assertNotNull(result.drugCard());
        assertEquals("999复方感冒灵颗粒", result.drugCard().getStr("name"));
        assertEquals("100", result.drugCard().getStr("libraryId"));
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("感冒灵怎么吃"));
        assertTrue(sysContent.contains("不得编造"));
        assertTrue(sysContent.contains("遵医嘱"));
        assertTrue(((CapturingEmitter) ctx.emitter()).hasEvent("drug_card"));
    }

    @Test
    void drug_candidate_recalls_mysql_regardless_of_legacy_kb_status() {
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        MedicineLibrary lib = new MedicineLibrary();
        lib.setId(7L);
        lib.setStatus("not_in_kb");
        lib.setTradeName("布洛芬缓释胶囊");
        lib.setGenericName("布洛芬");
        when(drugQuery.searchDrugCandidates(anyString(), anyInt())).thenReturn(List.of(lib));
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(anyString(), anyLong())).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("布洛芬怎么吃", "布洛芬");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.hasEvent("quick_reply"));
        verify(drugQuery).searchDrugCandidates(eq("布洛芬"), anyInt());
    }

    @Test
    void drug_confirm_mysql_miss_returns_not_found_without_card() {
        DrugKnowledgeQueryService drugQuery = mock(DrugKnowledgeQueryService.class);
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("drug"), anyLong())).thenReturn(
                JSONUtil.createObj().set("query", "这个怎么用")
                        .set("candidates", List.of("指南药")).toString());
        when(drugQuery.getDrugByName("指南药")).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                drugQuery, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("指南药");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.content().contains("暂未收录"));
        assertFalse(emitter.hasEvent("drug_card"));
        verify(drugQuery).getDrugByName("指南药");
    }

    @Test
    void mysql_drug_query_does_not_filter_by_kb_sync_status() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                MedicineLibrary.class);
        MedicineNameIndexService indexService = mock(MedicineNameIndexService.class);
        MedicineLibraryMapper mapper = mock(MedicineLibraryMapper.class);
        when(indexService.search("布洛芬", 5)).thenReturn(List.of());
        MedicineLibrary notInKb = new MedicineLibrary();
        notInKb.setId(9L);
        notInKb.setStatus("not_in_kb");
        notInKb.setTradeName("布洛芬片");
        when(mapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(notInKb));

        DrugKnowledgeQueryService service = new DrugKnowledgeQueryService(indexService, mapper);
        List<MedicineLibrary> result = service.searchDrugCandidates("布洛芬", 5);

        assertEquals(1, result.size());
        assertEquals(9L, result.get(0).getId());
        ArgumentCaptor<LambdaQueryWrapper<MedicineLibrary>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        String sqlSegment = captor.getValue().getSqlSegment();
        assertFalse(sqlSegment.toLowerCase().contains("status"));
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue("布洛芬"));
    }

    @Test
    void health_first_turn_emits_topic_quick_reply() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(null);
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class),
                mock(AgentRagChatService.class));

        HandlerContext ctx = context("最近总是失眠");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.hasEvent("quick_reply"));
        verify(store).put(eq("health"), anyLong(), anyString(), anyInt());
    }

    @Test
    void health_clarify_enhances_answer_with_qdrant_hits() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("CLARIFY", "失眠", null).serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        TextSegment segment = TextSegment.from("规律作息、睡前减少屏幕暴露有助于改善睡眠",
                new Metadata(Map.of("title", "睡眠卫生指南", "kb_type", "health_guide", "source", "健康科普专栏")));
        when(rag.retrieve(anyString())).thenReturn(List.of(new EmbeddingMatch<>(0.82, "p-1", null, segment)));
        when(rag.formatHitsContext(anyList())).thenCallRealMethod();
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("几天了"));

        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("【知识库检索结果】"));
        assertTrue(sysContent.contains("睡眠卫生指南"));
        assertTrue(sysContent.contains("健康科普专栏"));
        assertTrue(sysContent.contains("相似度=0.820"));
        assertTrue(sysContent.contains("规律作息"));
        verify(rag).retrieve(contains("失眠"));
    }

    @Test
    void health_clarify_falls_back_to_default_prompt_without_rag_hits() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("CLARIFY", "失眠", null).serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        when(rag.retrieve(anyString())).thenReturn(List.of());
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("一周以上"));

        assertFalse(result.handled());
        assertTrue(result.skipVectorRag());
        String sysContent = result.extraSystemMessages().get(0).getStr("content");
        assertTrue(sysContent.contains("请结合常规健康知识作答"));
        assertFalse(sysContent.contains("【知识库检索结果】"));
    }

    @Test
    void health_followup_queries_rag_with_topic_context() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(
                new com.mediwise.agent.workflow.state.WorkflowState.HealthState("FOLLOWUP", "失眠", "几天了").serialize());
        AgentRagChatService rag = mock(AgentRagChatService.class);
        when(rag.retrieve(anyString())).thenReturn(List.of());
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class), rag);

        ChatWorkflowDispatcher.RouteResult result = handler.handle(context("睡前能喝牛奶吗"));

        assertFalse(result.handled());
        verify(rag).retrieve(argThat(q -> q.contains("失眠") && q.contains("睡前能喝牛奶吗")));
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("睡前能喝牛奶吗"));
    }

    @Test
    void reminder_confirmation_creates_plan() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        String pending = JSONUtil.createObj()
                .set("summary", "每日3次 07:30/12:30/18:30")
                .set("request", JSONUtil.createObj()
                        .set("userMedicineId", 10)
                        .set("frequency", 3)
                        .set("times", List.of("07:30", "12:30", "18:30"))
                        .set("doseText", "1袋")
                        .set("repeatMode", "everyday")
                        .set("mealTiming", "after")).toString();
        when(store.get(eq("reminder"), anyLong())).thenReturn(pending);
        ReminderService reminderService = mock(ReminderService.class);
        ReminderResponse r1 = new ReminderResponse();
        r1.setMedicineName("999复方感冒灵颗粒");
        r1.setTime("07:30");
        r1.setDoseText("1袋");
        when(reminderService.createPlan(anyString(), any())).thenReturn(List.of(r1));

        ReminderSetupHandler handler = new ReminderSetupHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class),
                mock(AgentPromptProperties.class), mock(UserMedicineMapper.class),
                mock(ReminderMapper.class), reminderService, mock(ConversationMessageService.class),
                mock(com.mediwise.service.UserMedicineService.class),
                mock(com.mediwise.agent.workflow.service.MedicineNameIndexService.class),
                mock(OpenAiChatModel.class));

        HandlerContext ctx = context("确认创建提醒");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        assertTrue(((CapturingEmitter) ctx.emitter()).content().contains("提醒创建成功"));
        verify(reminderService).createPlan(eq("app_test"), any());
    }
}
