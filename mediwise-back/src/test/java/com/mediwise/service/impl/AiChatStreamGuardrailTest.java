package com.mediwise.service.impl;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.ConversationMessageService;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.agent.workflow.WorkflowTraceService;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.service.ai.DeepSeekMedicineClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Flow;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 主对话流式链路护栏测试：验证 RouteResult 的 disableWebSearch/temperatureOverride 生效、
 * 本轮额外 system 上下文位于历史之后，以及流异常中断时已输出正文与卡片仍被幂等落库。
 * <p>会话消息落库协作者使用手动 Fake 子类记录调用，避免并发后台线程与 Mockito 拦截器的偶发交互问题。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
class AiChatStreamGuardrailTest {

    private ChatWorkflowDispatcher dispatcher;
    private DeepSeekMedicineClient searchClient;
    private HttpClient httpClient;
    private AiChatServiceImpl service;
    private FakeConversationMessageService messageService;

    @BeforeEach
    void setUp() {
        AiChatSessionMapper sessionMapper = mock(AiChatSessionMapper.class);
        MedicineMapper medicineMapper = mock(MedicineMapper.class);
        ReminderMapper reminderMapper = mock(ReminderMapper.class);
        RedisUtil redisUtil = mock(RedisUtil.class);
        AiProperties aiProperties = new AiProperties();
        aiProperties.setDeepseekBaseUrl("https://api.deepseek.com");
        aiProperties.setDeepseekApiKey("test-key");
        aiProperties.setDeepseekModel("deepseek-chat");
        aiProperties.setChatTemperature(0.7);
        aiProperties.setDailyRateLimit(100);
        AgentPromptProperties promptProps = new AgentPromptProperties();
        AgentRagChatService ragService = mock(AgentRagChatService.class);
        searchClient = mock(DeepSeekMedicineClient.class);
        dispatcher = mock(ChatWorkflowDispatcher.class);
        WorkflowProperties workflowProps = new WorkflowProperties();
        WorkflowTraceService traceService = mock(WorkflowTraceService.class);
        messageService = new FakeConversationMessageService(sessionMapper);

        service = new AiChatServiceImpl(sessionMapper, medicineMapper, reminderMapper, redisUtil,
                aiProperties, promptProps, ragService, searchClient, dispatcher, workflowProps,
                messageService, traceService);
        httpClient = mock(HttpClient.class);
        ReflectionTestUtils.setField(service, "streamHttpClient", httpClient);
    }

    /**
     * 从 HttpRequest 的 BodyPublisher 读取完整请求体字符串。
     *
     * @param bodyPublisher 请求体发布器
     * @return UTF-8 文本
     */
    private String bodyText(HttpRequest.BodyPublisher bodyPublisher) throws Exception {
        StringBuilder sb = new StringBuilder();
        final Object lock = new Object();
        final boolean[] done = {false};
        bodyPublisher.subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                sb.append(new String(bytes, StandardCharsets.UTF_8));
            }

            @Override
            public void onError(Throwable throwable) {
                synchronized (lock) {
                    done[0] = true;
                    lock.notifyAll();
                }
            }

            @Override
            public void onComplete() {
                synchronized (lock) {
                    done[0] = true;
                    lock.notifyAll();
                }
            }
        });
        synchronized (lock) {
            while (!done[0]) {
                lock.wait(1000);
            }
        }
        return sb.toString();
    }

    /**
     * 简单轮询等待异步流任务完成指定条件。
     *
     * @param condition 等待条件
     * @param timeoutMs 最大等待毫秒数
     */
    private void await(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < deadline) {
            Thread.sleep(40);
        }
        assertTrue(condition.getAsBoolean(), "等待异步流处理完成超时");
    }

    /**
     * 准备会话实体与历史消息返回。
     *
     * @param sessionId 会话 ID
     */
    private void prepareSession(Long sessionId) {
        AiChatSession session = new AiChatSession();
        session.setId(sessionId);
        session.setUserId("u100");
        session.setTitle("用药咨询");
        AiChatSessionMapper sm = (AiChatSessionMapper) ReflectionTestUtils.getField(service, "sessionMapper");
        when(sm.selectById(sessionId)).thenReturn(session);
        messageService.history = JSONUtil.createArray().put(
                JSONUtil.createObj().set("role", "user").set("content", "历史消息阿莫西林"));
    }

    @Test
    void drug_pass_disables_web_search_moves_extra_system_after_history_and_overrides_temp() throws Exception {
        Long sid = 501L;
        prepareSession(sid);
        JSONObject card = JSONUtil.createObj().set("name", "布洛芬缓释胶囊");
        when(dispatcher.dispatch(anyString(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(new ChatWorkflowDispatcher.RouteResult(false, "布洛芬缓释胶囊",
                        List.of(JSONUtil.createObj().set("role", "system").set("content", "本轮药品说明书资料约束")),
                        null, card, null, true, true, 0.2));

        HttpResponse<InputStream> httpResp = mock(HttpResponse.class);
        when(httpResp.statusCode()).thenReturn(200);
        when(httpResp.body()).thenReturn(new ByteArrayInputStream(
                ("data: {\"choices\":[{\"delta\":{\"content\":\"好的\"}}]}\n\ndata: [DONE]\n\n").getBytes(StandardCharsets.UTF_8)));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(httpResp);

        AiChatSendRequest req = new AiChatSendRequest();
        req.setSessionId(sid);
        req.setMessage("布洛芬缓释胶囊");
        req.setWebSearch(true);
        service.sendStream("u100", req);

        await(() -> !messageService.exchanges.isEmpty(), 3000);
        verify(searchClient, never()).search(anyString(), anyString());

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(reqCaptor.capture(), any(HttpResponse.BodyHandler.class));
        String jsonBody = bodyText(reqCaptor.getValue().bodyPublisher().orElseThrow());
        JSONObject body = JSONUtil.parseObj(jsonBody);
        assertEquals(0.2, body.getDouble("temperature"));

        JSONArray msgs = body.getJSONArray("messages");
        int historyIdx = -1;
        int extraIdx = -1;
        for (int i = 0; i < msgs.size(); i++) {
            String c = msgs.getJSONObject(i).getStr("content", "");
            if (c.contains("历史消息阿莫西林")) historyIdx = i;
            if (c.contains("本轮药品说明书资料约束")) extraIdx = i;
        }
        assertTrue(historyIdx >= 0 && extraIdx > historyIdx, "本轮药品资料上下文必须排在历史消息之后");
        assertEquals("布洛芬缓释胶囊", messageService.exchanges.get(0).userText());
        assertEquals("好的", messageService.exchanges.get(0).assistantText());
    }

    @Test
    void mid_stream_exception_still_persists_partial_content_and_card() throws Exception {
        Long sid = 502L;
        prepareSession(sid);
        JSONObject card = JSONUtil.createObj().set("name", "布洛芬缓释胶囊");
        when(dispatcher.dispatch(anyString(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(new ChatWorkflowDispatcher.RouteResult(false, "布洛芬缓释胶囊",
                        List.of(), null, card, null, true, true, 0.2));

        // 一行完整 SSE + 换行后，在第二次读取时抛 IOException；覆盖 read(byte[],int,int) 确保先吐出首行再断流
        byte[] firstChunk = "data: {\"choices\":[{\"delta\":{\"content\":\"前半段答案\"}}]}\n\n".getBytes(StandardCharsets.UTF_8);
        InputStream brokenStream = new InputStream() {
            private int pos = 0;

            @Override
            public int read() throws IOException {
                if (pos < firstChunk.length) {
                    return firstChunk[pos++] & 0xff;
                }
                throw new IOException("模拟上游网络读取中断");
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (pos >= firstChunk.length) {
                    throw new IOException("模拟上游网络读取中断");
                }
                int n = Math.min(len, firstChunk.length - pos);
                System.arraycopy(firstChunk, pos, b, off, n);
                pos += n;
                return n;
            }
        };
        HttpResponse<InputStream> httpResp = mock(HttpResponse.class);
        when(httpResp.statusCode()).thenReturn(200);
        when(httpResp.body()).thenReturn(brokenStream);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(httpResp);

        AiChatSendRequest req = new AiChatSendRequest();
        req.setSessionId(sid);
        req.setMessage("布洛芬怎么吃");
        service.sendStream("u100", req);

        await(() -> !messageService.exchanges.isEmpty(), 3000);
        FakeConversationMessageService.ExchangeRecord rec = messageService.exchanges.get(0);
        assertEquals("布洛芬怎么吃", rec.userText());
        assertEquals("前半段答案", rec.assistantText());
        assertEquals(card, rec.drugCard());
        assertEquals(1, messageService.exchanges.size(), "异常路径与正常路径不得重复落库同一轮问答");
    }

    /**
     * 手动实现的会话消息服务 Fake：重写计数、历史与落库方法，线程安全记录所有 appendExchange 调用。
     */
    private static class FakeConversationMessageService extends ConversationMessageService {
        /** 预置历史消息 */
        volatile JSONArray history = JSONUtil.createArray();
        /** 落库记录列表（CopyOnWriteArrayList 支持后台写入、测试线程读取） */
        final List<ExchangeRecord> exchanges = new CopyOnWriteArrayList<>();

        FakeConversationMessageService(AiChatSessionMapper sessionMapper) {
            super(null, null, sessionMapper, null);
        }

        @Override
        public int count(Long sessionId) {
            return 4;
        }

        @Override
        public int maxSeq(Long sessionId) {
            return 4;
        }

        @Override
        public JSONArray modelHistory(Long sessionId, int limit) {
            return history;
        }

        @Override
        public synchronized void appendExchange(AiChatSession session, String userText, String assistantText,
                                                JSONObject drugCard, JSONObject quickReply) {
            appendExchange(session, userText, assistantText, drugCard, quickReply, "COMPLETE");
        }

        @Override
        public synchronized void appendExchange(AiChatSession session, String userText, String assistantText,
                                                JSONObject drugCard, JSONObject quickReply, String status) {
            exchanges.add(new ExchangeRecord(userText, assistantText, drugCard, quickReply, status));
        }

        /**
         * 一条落库记录。
         *
         * @param userText      用户消息
         * @param assistantText 助手正文
         * @param drugCard      药品卡片
         * @param quickReply    快捷回复
         * @param status        消息状态
         */
        record ExchangeRecord(String userText, String assistantText, JSONObject drugCard, JSONObject quickReply,
                              String status) {
        }
    }
}
