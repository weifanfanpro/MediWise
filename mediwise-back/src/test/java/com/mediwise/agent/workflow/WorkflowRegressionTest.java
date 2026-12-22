package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.DrugConsultHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.HealthQaHandler;
import com.mediwise.agent.workflow.handler.ReminderSetupHandler;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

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
                .drugNameHint("")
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
        AgentRagChatService rag = mock(AgentRagChatService.class);
        when(rag.retrieveDrugCandidates(anyString(), anyString(), anyInt(), anyDouble())).thenReturn(List.of());
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(anyString(), anyLong())).thenReturn(null);
        DrugConsultHandler handler = new DrugConsultHandler(
                rag, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("阿莫西林胶囊怎么吃");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.content().contains("只能回答系统中已审核录入的药品"));
        assertFalse(emitter.hasEvent("drug_card"));
    }

    @Test
    void drug_candidate_confirmation_emits_card_and_returns_pass() {
        AgentRagChatService rag = mock(AgentRagChatService.class);
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("drug"), anyLong())).thenReturn(
                JSONUtil.createObj().set("query", "感冒灵怎么吃")
                        .set("candidates", List.of("999复方感冒灵颗粒")).toString());
        Document doc = new Document("【适应症】感冒\n【用法用量】一次1袋，一日3次",
                Map.of("drug_name", "999复方感冒灵颗粒", "trade_name", "999复方感冒灵颗粒",
                        "generic_name", "复方感冒灵颗粒", "doc_id", "doc-1"));
        when(rag.retrieveDrug("999复方感冒灵颗粒")).thenReturn(List.of(doc));
        DrugConsultHandler handler = new DrugConsultHandler(
                rag, store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("999复方感冒灵颗粒");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertFalse(result.handled());
        assertNotNull(result.drugCard());
        assertEquals("999复方感冒灵颗粒", result.drugCard().getStr("name"));
        assertTrue(result.extraSystemMessages().get(0).getStr("content").contains("感冒灵怎么吃"));
        assertTrue(((CapturingEmitter) ctx.emitter()).hasEvent("drug_card"));
    }

    @Test
    void health_first_turn_emits_topic_quick_reply() {
        WorkflowStateStore store = mock(WorkflowStateStore.class);
        when(store.get(eq("health"), anyLong())).thenReturn(null);
        HealthQaHandler handler = new HealthQaHandler(
                store, support(), new WorkflowProperties(), mock(WorkflowTraceService.class));

        HandlerContext ctx = context("最近总是失眠");
        ChatWorkflowDispatcher.RouteResult result = handler.handle(ctx);

        assertTrue(result.handled());
        CapturingEmitter emitter = (CapturingEmitter) ctx.emitter();
        assertTrue(emitter.hasEvent("quick_reply"));
        verify(store).put(eq("health"), anyLong(), anyString(), anyInt());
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
