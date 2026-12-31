package com.mediwise.service.impl;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.ConversationMessageService;
import com.mediwise.agent.workflow.handler.ChitchatHandler;
import com.mediwise.agent.workflow.handler.HandlerContext;
import com.mediwise.agent.workflow.handler.WorkflowHandlerSupport;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.ConversationMessage;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.ConversationMessageMapper;
import com.mediwise.mapper.MessageInteractionMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 通用对话流程专项测试：RAG 零命中不注入无资料提示、闲聊跳过 RAG、固定模板回复不扣模型配额、
 * 多轮查询改写与 token 预算、消息状态与级联删除、增量帧自描述类型。
 *
 * @author mediwise
 * @date 2026/12/31
 */
class GeneralChatFlowTest {

    @Test
    @SuppressWarnings("unchecked")
    void rag_zero_hits_is_inactive_and_does_not_inject_no_context_prompt() {
        AgentProperties props = new AgentProperties();
        props.setEnabled(true);
        props.getRag().setEnabled(true);
        props.getRag().setSimilarityThreshold(0.45);

        AgentPromptProperties prompts = new AgentPromptProperties();
        prompts.setPersona("你是依尼");
        prompts.setNoContext("知识库没有资料，请如实说明未检索到");
        prompts.setRagAnswer("按资料回答");

        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(
                dev.langchain4j.model.output.Response.from(Embedding.from(new float[]{0.1f, 0.2f})));
        EmbeddingStore<TextSegment> store = mock(EmbeddingStore.class);
        EmbeddingSearchResult<TextSegment> searchResult = mock(EmbeddingSearchResult.class);
        when(searchResult.matches()).thenReturn(List.of());
        when(store.search(any())).thenReturn(searchResult);
        ObjectProvider<EmbeddingStore<TextSegment>> storeProvider = mock(ObjectProvider.class);
        when(storeProvider.getIfAvailable()).thenReturn(store);
        ObjectProvider<EmbeddingModel> modelProvider = mock(ObjectProvider.class);
        when(modelProvider.getIfAvailable()).thenReturn(model);

        AgentRagChatService rag = new AgentRagChatService(props, prompts, storeProvider, modelProvider);
        AgentRagChatService.AugmentResult zero = rag.tryAugment("今天心情不太好，陪我聊聊", null);

        assertTrue(zero.skipped());
        assertFalse(zero.used(), "RAG 零命中必须返回未使用结果，禁止把 noContext 提示塞给闲聊/通用问答");
        assertNull(zero.systemPrompt());

        // 有命中时才返回 RAG 提示词
        when(searchResult.matches()).thenReturn(List.of());
        dev.langchain4j.store.embedding.EmbeddingMatch<TextSegment> m =
                new dev.langchain4j.store.embedding.EmbeddingMatch<>(0.8, "id1", null,
                        dev.langchain4j.data.segment.TextSegment.from("失眠护理建议"));
        when(searchResult.matches()).thenReturn(List.of(m));
        AgentRagChatService.AugmentResult hit = rag.tryAugment("失眠怎么办", null);
        assertTrue(hit.used());
        assertTrue(hit.systemPrompt().contains("失眠护理建议"));
        assertFalse(hit.systemPrompt().contains("知识库没有资料"));
    }

    @Test
    void chitchat_skips_vector_rag_and_fixed_replies_do_not_consume_model_quota() {
        HandlerContext ctx = HandlerContext.builder()
                .userId("u1").session(session(9L)).request(req("你好")).emitter(new NoopEmitter())
                .cancelled(new AtomicBoolean(false)).reqMsgId(1).respMsgId(2).rateKey("rate").build();
        com.mediwise.agent.workflow.ChatWorkflowDispatcher.RouteResult chatRes =
                new ChitchatHandler(new AgentPromptProperties()).handle(ctx);
        assertFalse(chatRes.handled());
        assertTrue(chatRes.skipVectorRag(), "闲聊板块应设置 skipVectorRag=true 避免默认走向量检索");

        RedisUtil redisUtil = mock(RedisUtil.class);
        ConversationMessageService convService = mock(ConversationMessageService.class);
        WorkflowHandlerSupport support = new WorkflowHandlerSupport(new com.mediwise.agent.workflow.WorkflowProperties(),
                new AiProperties(), redisUtil, mock(AiChatSessionMapper.class), convService,
                mock(com.mediwise.mapper.MedicineLibraryMapper.class));
        support.sendFixedReply("u1", ctx.session(), ctx.request(), ctx.emitter(), ctx.cancelled(),
                1, 2, "请选择药品", "rate", null, null);

        verify(redisUtil, never()).increment(anyString());
        verify(redisUtil, never()).incrementWithTtlSeconds(anyString(), anyLong());
    }



    @Test
    void query_rewrite_and_token_budget_helpers_work_offline() {
        AiProperties aiProps = new AiProperties();
        AiChatServiceImpl service = minimalService(aiProps);

        JSONArray history = new JSONArray();
        history.put(JSONUtil.createObj().set("role", "user").set("content", "布洛芬缓释胶囊有什么功效"));
        history.put(JSONUtil.createObj().set("role", "assistant").set("content", "主要用于解热镇痛……"));
        String q = ReflectionTestUtils.invokeMethod(service, "buildStandaloneQuery", "那它多少钱一盒？", null, history);
        assertNotNull(q);
        assertTrue(q.contains("布洛芬缓释胶囊") && q.contains("多少钱一盒"), "短指代追问应拼接历史主题补全检索词");

        JSONArray longHist = new JSONArray();
        String filler = "这段内容用于测试历史预算裁剪功能包含中文与English混排token估算。";
        for (int i = 0; i < 20; i++) {
            longHist.put(JSONUtil.createObj().set("role", i % 2 == 0 ? "user" : "assistant").set("content", filler + i));
        }
        List<JSONObject> trimmed = ReflectionTestUtils.invokeMethod(service, "buildTokenBudgetedHistory", longHist, 200);
        assertNotNull(trimmed);
        assertFalse(trimmed.isEmpty());
        assertEquals("user", trimmed.get(0).getStr("role"), "裁剪后第一条历史必须为 user 角色保证轮次配对");
        assertTrue(trimmed.size() < longHist.size(), "超预算时必须淘汰部分最旧历史");
        assertEquals(longHist.getJSONObject(longHist.size() - 1).getStr("content"), trimmed.get(trimmed.size() - 1).getStr("content"));
    }

    @Test
    void message_service_persists_status_cascades_delete_and_marks_history_note() {
        ConversationMessageMapper msgMapper = mock(ConversationMessageMapper.class);
        MessageInteractionMapper itMapper = mock(MessageInteractionMapper.class);
        AiChatSessionMapper sessionMapper = mock(AiChatSessionMapper.class);
        ConversationMessageService service = new ConversationMessageService(msgMapper, itMapper, sessionMapper,
                mock(RedisUtil.class));

        when(msgMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            ConversationMessage m = inv.getArgument(0);
            m.setId(m.getSeq().longValue());
            return 1;
        }).when(msgMapper).insert(any(ConversationMessage.class));

        service.appendExchange(session(7L), "我的问题", "半截回答", null, null, "INTERRUPTED");

        ArgumentCaptor<ConversationMessage> cap = ArgumentCaptor.forClass(ConversationMessage.class);
        verify(msgMapper, times(2)).insert(cap.capture());
        assertEquals("COMPLETE", cap.getAllValues().get(0).getStatus());
        assertEquals("INTERRUPTED", cap.getAllValues().get(1).getStatus());

        when(msgMapper.selectList(any())).thenReturn(new ArrayList<>(cap.getAllValues()));
        when(itMapper.selectList(any())).thenReturn(List.of());
        String pageFirst = service.page(7L, 0, 20).getJSONObject(1).toString();
        JSONObject assistantJson = JSONUtil.parseObj(pageFirst);
        assertEquals("INTERRUPTED", assistantJson.getStr("status"));

        JSONArray modelHist = service.modelHistory(7L, 10);
        assertTrue(modelHist.getJSONObject(1).getStr("content").contains("中断"), "给模型的上下文应标注该历史回复曾被中断");

        service.deleteSessionData(7L);
        verify(itMapper).delete(any());
        verify(msgMapper).delete(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void delta_frames_carry_explicit_type_without_relying_on_cross_frame_state() throws Exception {
        AiChatServiceImpl service = minimalService(new AiProperties());
        SseEmitter emitter = mock(SseEmitter.class);
        AtomicBoolean cancelled = new AtomicBoolean(false);

        ReflectionTestUtils.invokeMethod(service, "sendContentDelta", emitter, cancelled, "正式答案片段", "RESPONSE");
        ReflectionTestUtils.invokeMethod(service, "sendContentDelta", emitter, cancelled, "思考片段", "THINK");

        ArgumentCaptor<SseEmitter.SseEventBuilder> cap = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        verify(emitter, times(2)).send(cap.capture());
        List<Set<?>> built = new ArrayList<>();
        for (SseEmitter.SseEventBuilder b : cap.getAllValues()) {
            built.add(b.build());
        }
        String first = dataString(built.get(0));
        String second = dataString(built.get(1));
        assertTrue(first.contains("\"t\":\"RESPONSE\"") && first.contains("\"o\":\"APPEND\"") && first.contains("\"p\""));
        assertTrue(second.contains("\"t\":\"THINK\""), "即使上一帧丢失，单帧 t 字段也能明确区分思考增量");
    }

    private String dataString(Set<?> set) {
        StringBuilder sb = new StringBuilder();
        for (Object o : set) {
            if (o instanceof org.springframework.http.converter.json.MappingJackson2HttpMessageConverter) continue;
            try {
                Object data = o.getClass().getMethod("getData").invoke(o);
                sb.append(data.toString());
            } catch (Exception ignore) {
                sb.append(o.toString());
            }
        }
        return sb.toString();
    }

    private AiChatServiceImpl minimalService(AiProperties aiProps) {
        return new AiChatServiceImpl(mock(AiChatSessionMapper.class), mock(com.mediwise.mapper.MedicineMapper.class),
                mock(com.mediwise.mapper.ReminderMapper.class), mock(RedisUtil.class), aiProps,
                new AgentPromptProperties(), mock(AgentRagChatService.class),
                mock(com.mediwise.service.ai.DeepSeekMedicineClient.class),
                mock(com.mediwise.agent.workflow.ChatWorkflowDispatcher.class),
                new com.mediwise.agent.workflow.WorkflowProperties(),
                mock(ConversationMessageService.class), mock(com.mediwise.agent.workflow.WorkflowTraceService.class));
    }

    private AiChatSession session(Long id) {
        AiChatSession s = new AiChatSession();
        s.setId(id);
        s.setUserId("u1");
        return s;
    }

    private AiChatSendRequest req(String msg) {
        AiChatSendRequest r = new AiChatSendRequest();
        r.setMessage(msg);
        return r;
    }

    private static class NoopEmitter implements com.mediwise.agent.workflow.ChatWorkflowDispatcher.WorkflowEmitter {
        @Override public void sendEvent(String name, String json) {}
        @Override public void sendData(String json) {}
        @Override public void complete() {}
    }
}
