package com.mediwise.service.impl;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.service.AgentRagChatService;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.dto.response.WebSearchHitVO;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.Reminder;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.service.AiChatService;
import com.mediwise.service.ai.DeepSeekMedicineClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_AI_CHAT;

/**
 * {@inheritDoc}
 * <p>实现：可选知识库 RAG 增强后调用 DeepSeek、会话持久化，并按用户做对话频率限制。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatServiceImpl implements AiChatService {

    private final AiChatSessionMapper sessionMapper;
    private final MedicineMapper medicineMapper;
    private final ReminderMapper reminderMapper;
    private final RedisUtil redisUtil;
    private final AiProperties aiProperties;
    private final AgentPromptProperties promptProperties;
    private final AgentRagChatService agentRagChatService;
    private final DeepSeekMedicineClient deepSeekMedicineClient;
    private final ChatWorkflowDispatcher chatWorkflowDispatcher;
    private final WorkflowProperties workflowProperties;

    /** 流式调用上游模型专用 HTTP 客户端与线程池。 */
    private final HttpClient streamHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private final ExecutorService streamExecutor = Executors.newCachedThreadPool();

    /** 历史会话列表缓存前缀（仅存摘要列，不含 messages 大字段）。 */
    private static final String REDIS_CHAT_SESSIONS = "ai:chat:sessions:";

    @Override
    public List<AiChatSession> getSessions(String userId) {
        String cacheKey = REDIS_CHAT_SESSIONS + userId;
        String cached = redisUtil.get(cacheKey);
        if (StringUtils.hasText(cached)) {
            try {
                return JSONUtil.toList(cached, AiChatSession.class);
            } catch (Exception ignore) {
                redisUtil.delete(cacheKey);
            }
        }
        List<AiChatSession> list = sessionMapper.selectList(
                new LambdaQueryWrapper<AiChatSession>()
                        .select(AiChatSession::getId, AiChatSession::getUserId,
                                AiChatSession::getTitle, AiChatSession::getCreatedAt, AiChatSession::getUpdatedAt)
                        .eq(AiChatSession::getUserId, userId)
                        .orderByDesc(AiChatSession::getUpdatedAt));
        redisUtil.set(cacheKey, JSONUtil.toJsonStr(list), 10, TimeUnit.MINUTES);
        return list;
    }

    private void evictSessionsCache(String userId) {
        redisUtil.delete(REDIS_CHAT_SESSIONS + userId);
    }

    @Override
    public AiChatSession getSessionDetail(String userId, Long sessionId) {
        log.info("getSessionDetail: userId={}, sessionId={}", userId, sessionId);
        AiChatSession session = sessionMapper.selectById(sessionId);
        log.info("getSessionDetail: session={}", session);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException("会话不存在");
        }
        return session;
    }

    @Override
    public void deleteSession(String userId, Long sessionId) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException("会话不存在");
        }
        sessionMapper.deleteById(sessionId);
        evictSessionsCache(userId);
    }

    @Override
    public AiChatSession renameSession(String userId, Long sessionId, String title) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException("会话不存在");
        }
        String trimmed = title == null ? "" : title.trim();
        if (!StringUtils.hasText(trimmed)) {
            throw new BizException("标题不能为空");
        }
        if (trimmed.length() > 40) {
            trimmed = trimmed.substring(0, 40);
        }
        session.setTitle(trimmed);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        evictSessionsCache(userId);
        // 列表缓存只存摘要，详情 messages 不必回传
        session.setMessages(null);
        return session;
    }

    @Override
    public AiChatResponse send(String userId, AiChatSendRequest request) {
        String rateKey = REDIS_RATE_AI_CHAT + userId;
        String count = redisUtil.get(rateKey);
        int dailyRateLimit = Math.max(1, aiProperties.getDailyRateLimit());
        if (count != null && Integer.parseInt(count) >= dailyRateLimit) {
            throw new BizException("请求过于频繁，请稍后再试");
        }

        AiChatSession session;
        if (request.getSessionId() != null) {
            session = sessionMapper.selectById(request.getSessionId());
            if (session == null || !session.getUserId().equals(userId)) {
                throw new BizException("会话不存在");
            }
        } else {
            session = new AiChatSession();
            session.setUserId(userId);
            session.setTitle(request.getMessage().substring(0, Math.min(request.getMessage().length(), 20)));
            session.setMessages("[]");
            session.setCreatedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.insert(session);
            evictSessionsCache(userId);
        }

        // 咨询药品：先解析药名，供 RAG 过滤；字段摘要仍作为额外 system 上下文
        String drugNameHint = null;
        Medicine consultMedicine = null;
        if (request.getConsultMedicineId() != null) {
            consultMedicine = medicineMapper.selectById(request.getConsultMedicineId());
            if (consultMedicine != null && StringUtils.hasText(consultMedicine.getTradeName())) {
                drugNameHint = consultMedicine.getTradeName();
            }
        }

        boolean wantRag = !Boolean.FALSE.equals(request.getUseKnowledgeBase());
        AgentRagChatService.AugmentResult rag = wantRag
                ? agentRagChatService.tryAugment(request.getMessage(), drugNameHint)
                : AgentRagChatService.AugmentResult.inactive();

        List<JSONObject> messages = new ArrayList<>();
        // RAG 未启用时用 prompts.chat-system；若未配置则回退 persona
        String fallbackSystem = StringUtils.hasText(promptProperties.getChatSystem())
                ? promptProperties.getChatSystem()
                : promptProperties.getPersona();
        String systemContent = rag.used() ? rag.systemPrompt() : fallbackSystem;
        messages.add(JSONUtil.createObj().set("role", "system").set("content", systemContent));

        if (session.getMessages() != null) {
            JSONArray existing = JSONUtil.parseArray(session.getMessages());
            for (int i = 0; i < existing.size(); i++) {
                messages.add(existing.getJSONObject(i));
            }
        }

        if (consultMedicine != null) {
            String context = String.format("用户正在咨询药品：%s\n适应症：%s\n用量：%s\n禁忌：%s",
                    consultMedicine.getTradeName(), consultMedicine.getIndication(),
                    consultMedicine.getDosageSummary(), consultMedicine.getContraindications());
            messages.add(JSONUtil.createObj().set("role", "system").set("content", context));
        }

        boolean deepThinking = Boolean.TRUE.equals(request.getDeepThinking());
        boolean webSearch = Boolean.TRUE.equals(request.getWebSearch());

        if (webSearch && isOfficialDeepSeek()) {
            appendWebSearchContext(messages, request.getMessage());
        }

        messages.add(JSONUtil.createObj().set("role", "user").set("content", request.getMessage()));

        // OpenAI 兼容 chat.completions
        JSONObject body = buildChatRequestBody(messages, deepThinking, webSearch, false);

        String chatUrl = aiProperties.chatCompletionsUrl();
        String result;
        try {
            result = HttpUtil.createPost(chatUrl)
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(30_000, aiProperties.getChatTimeoutMs()))
                    .execute()
                    .body();
        } catch (Exception e) {
            log.error("调用DeepSeek API网络异常: {}", e.getMessage(), e);
            throw new BizException("AI服务网络异常，请检查网络后重试");
        }

        JSONObject json = JSONUtil.parseObj(result);

        // 检查 API 是否返回错误
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            log.error("DeepSeek API返回错误: {}", errMsg);
            throw new BizException("AI服务异常：" + (errMsg != null ? errMsg : "未知错误"));
        }

        JSONArray choices = json.getJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            log.error("DeepSeek API返回空choices，原始响应: {}", result);
            throw new BizException("AI服务返回数据异常，请稍后重试");
        }

        JSONObject choice = choices.getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        if (message == null) {
            log.error("DeepSeek API返回空message，原始响应: {}", result);
            throw new BizException("AI服务返回数据异常，请稍后重试");
        }

        String content = message.getStr("content");
        // 未开启深度思考时不返回思考过程，避免默认模型吐出的 reasoning_content 干扰前端
        String reasoning = deepThinking ? message.getStr("reasoning_content") : null;

        JSONObject assistantMsg = JSONUtil.createObj().set("role", "assistant").set("content", content);
        messages.add(assistantMsg);

        JSONArray msgArray = JSONUtil.createArray();
        for (JSONObject msg : messages) {
            if (!"system".equals(msg.getStr("role"))) {
                msgArray.add(msg);
            }
        }
        session.setMessages(msgArray.toString());
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        evictSessionsCache(userId);

        redisUtil.increment(rateKey);
        if (count == null) {
            redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
        }

        return AiChatResponse.builder()
                .sessionId(session.getId())
                .title(session.getTitle())
                .content(content)
                .reasoning(reasoning)
                .deepThinking(deepThinking)
                .knowledgeUsed(rag.used())
                .knowledgeHitCount(rag.used() ? rag.hitCount() : null)
                .build();
    }

    @Override
    public SseEmitter sendStream(String userId, AiChatSendRequest request) {
        String rateKey = REDIS_RATE_AI_CHAT + userId;
        String count = redisUtil.get(rateKey);
        int dailyRateLimit = Math.max(1, aiProperties.getDailyRateLimit());
        if (count != null && Integer.parseInt(count) >= dailyRateLimit) {
            throw new BizException("请求过于频繁，请稍后再试");
        }

        AiChatSession session;
        if (request.getSessionId() != null) {
            session = sessionMapper.selectById(request.getSessionId());
            if (session == null || !session.getUserId().equals(userId)) {
                throw new BizException("会话不存在");
            }
        } else {
            session = new AiChatSession();
            session.setUserId(userId);
            session.setTitle(request.getMessage().substring(0, Math.min(request.getMessage().length(), 20)));
            session.setMessages("[]");
            session.setCreatedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.insert(session);
            evictSessionsCache(userId);
        }

        int existingCount = 0;
        if (session.getMessages() != null) {
            existingCount = JSONUtil.parseArray(session.getMessages()).size();
        }

        SseEmitter emitter = new SseEmitter(Math.max(120_000L, aiProperties.getChatTimeoutMs() + 30_000L));
        AtomicBoolean cancelled = new AtomicBoolean(false);
        emitter.onCompletion(() -> cancelled.set(true));
        emitter.onTimeout(() -> cancelled.set(true));
        emitter.onError(ex -> cancelled.set(true));

        int reqMsgId = existingCount + 1;
        int respMsgId = existingCount + 2;
        AiChatSession finalSession = session;
        String finalCount = count;

        streamExecutor.execute(() -> {
            // 1. Agent 工作流：意图识别 → 板块路由；handled=true 表示已完整回复
            ChatWorkflowDispatcher.RouteResult route = ChatWorkflowDispatcher.RouteResult.pass();
            if (workflowProperties.isEnabled()) {
                try {
                    route = chatWorkflowDispatcher.dispatch(
                            userId, finalSession, request, emitter, cancelled, reqMsgId, respMsgId, finalCount);
                } catch (Exception e) {
                    log.warn("工作流分发异常，回退直聊流程: {}", e.getMessage(), e);
                }
            }
            if (route.handled()) {
                return;
            }

            // 2. 原有 RAG 直聊流程（药名提示可被意图识别结果增强）
            String drugNameHint = null;
            Medicine consultMedicine = null;
            if (request.getConsultMedicineId() != null) {
                consultMedicine = medicineMapper.selectById(request.getConsultMedicineId());
                if (consultMedicine != null && StringUtils.hasText(consultMedicine.getTradeName())) {
                    drugNameHint = consultMedicine.getTradeName();
                }
            }
            if (StringUtils.hasText(route.drugNameHint())) {
                drugNameHint = route.drugNameHint();
            }

            boolean wantRag = !Boolean.FALSE.equals(request.getUseKnowledgeBase());
            AgentRagChatService.AugmentResult rag = wantRag
                    ? agentRagChatService.tryAugment(request.getMessage(), drugNameHint)
                    : AgentRagChatService.AugmentResult.inactive();

            List<JSONObject> messages = new ArrayList<>();
            String fallbackSystem = StringUtils.hasText(promptProperties.getChatSystem())
                    ? promptProperties.getChatSystem()
                    : promptProperties.getPersona();
            String systemContent = rag.used() ? rag.systemPrompt() : fallbackSystem;
            messages.add(JSONUtil.createObj().set("role", "system").set("content", systemContent));
            // 工作流板块注入的额外 system 上下文（如健康主题引导）
            messages.addAll(route.extraSystemMessages());

            if (finalSession.getMessages() != null) {
                JSONArray existing = JSONUtil.parseArray(finalSession.getMessages());
                for (int i = 0; i < existing.size(); i++) {
                    JSONObject history = existing.getJSONObject(i);
                    messages.add(JSONUtil.createObj()
                            .set("role", history.getStr("role"))
                            .set("content", history.getStr("content")));
                }
            }

            if (consultMedicine != null) {
                String context = String.format("用户正在咨询药品：%s\n适应症：%s\n用量：%s\n禁忌：%s",
                        consultMedicine.getTradeName(), consultMedicine.getIndication(),
                        consultMedicine.getDosageSummary(), consultMedicine.getContraindications());
                messages.add(JSONUtil.createObj().set("role", "system").set("content", context));
            }

            boolean deepThinking = Boolean.TRUE.equals(request.getDeepThinking());
            boolean webSearch = Boolean.TRUE.equals(request.getWebSearch());

            if (webSearch && isOfficialDeepSeek()) {
                appendWebSearchContext(messages, request.getMessage());
            }

            messages.add(JSONUtil.createObj().set("role", "user").set("content", request.getMessage()));

            JSONObject body = buildChatRequestBody(messages, deepThinking, webSearch, true);

            runDeepSeekStream(
                    emitter, cancelled, finalSession, messages, body,
                    deepThinking, webSearch, reqMsgId, respMsgId, rateKey, finalCount,
                    route.afterFinish(), route.drugCard(), route.quickReply()
            );
        });

        return emitter;
    }

    /**
     * 读取上游 OpenAI 兼容 SSE，转换为 DeepSeek 网页端协议格式下发给前端。
     */
    private void runDeepSeekStream(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            AiChatSession session,
            List<JSONObject> messages,
            JSONObject body,
            boolean deepThinking,
            boolean webSearch,
            int reqMsgId,
            int respMsgId,
            String rateKey,
            String rateCountBefore,
            Runnable afterFinish,
            JSONObject drugCard,
            JSONObject quickReply
    ) {
        StringBuilder fullContent = new StringBuilder();
        int totalTokens = 0;
        boolean responseInitialized = false;
        String currentFragmentType = null; // "THINK" or "RESPONSE"
        boolean appendPathSentForCurrentFragment = false;
        int fragmentIdSeq = 0;

        try {
            double nowSec = System.currentTimeMillis() / 1000.0;
            // 1. ready + update_session
            sendEvent(emitter, cancelled, "ready", JSONUtil.createObj()
                    .set("session_id", session.getId())
                    .set("request_message_id", reqMsgId)
                    .set("response_message_id", respMsgId)
                    .set("model_type", deepThinking ? "reasoner" : "default")
                    .toString());
            sendEvent(emitter, cancelled, "update_session", JSONUtil.createObj()
                    .set("updated_at", nowSec)
                    .toString());

            HttpRequest httpReq = HttpRequest.newBuilder()
                    .uri(URI.create(aiProperties.chatCompletionsUrl()))
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .timeout(Duration.ofMillis(Math.max(60_000, aiProperties.getChatTimeoutMs())))
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<InputStream> resp = streamHttpClient.send(
                    httpReq, HttpResponse.BodyHandlers.ofInputStream());

            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                String errBody = new String(resp.body().readAllBytes(), StandardCharsets.UTF_8);
                log.error("DeepSeek 流式 HTTP {} : {}", resp.statusCode(), errBody);
                sendErrorAndClose(emitter, cancelled, "AI 服务异常（HTTP " + resp.statusCode() + "）");
                return;
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                while (!cancelled.get() && (line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty() || "[DONE]".equals(payload)) {
                        if ("[DONE]".equals(payload)) break;
                        continue;
                    }

                    JSONObject chunk;
                    try {
                        chunk = JSONUtil.parseObj(payload);
                    } catch (Exception ignore) {
                        continue;
                    }

                    JSONObject usage = chunk.getJSONObject("usage");
                    if (usage != null && usage.containsKey("total_tokens")) {
                        totalTokens = usage.getInt("total_tokens", totalTokens);
                    }

                    JSONArray choices = chunk.getJSONArray("choices");
                    if (choices == null || choices.isEmpty()) continue;
                    JSONObject delta = choices.getJSONObject(0).getJSONObject("delta");
                    if (delta == null) continue;

                    String reasoningDelta = deepThinking ? delta.getStr("reasoning_content") : null;
                    String contentDelta = delta.getStr("content");

                    // 优先处理思考增量
                    if (reasoningDelta != null && !reasoningDelta.isEmpty()) {
                        if (!responseInitialized) {
                            fragmentIdSeq++;
                            sendInitResponse(emitter, cancelled, respMsgId, reqMsgId,
                                    deepThinking, webSearch, fragmentIdSeq, "THINK", reasoningDelta);
                            responseInitialized = true;
                            currentFragmentType = "THINK";
                            appendPathSentForCurrentFragment = false;
                        } else if (!"THINK".equals(currentFragmentType)) {
                            fragmentIdSeq++;
                            sendAppendFragment(emitter, cancelled, fragmentIdSeq, "THINK", reasoningDelta);
                            currentFragmentType = "THINK";
                            appendPathSentForCurrentFragment = false;
                        } else {
                            sendContentDelta(emitter, cancelled, reasoningDelta, appendPathSentForCurrentFragment);
                            appendPathSentForCurrentFragment = true;
                        }
                    }

                    // 处理正文增量
                    if (contentDelta != null && !contentDelta.isEmpty()) {
                        fullContent.append(contentDelta);
                        if (!responseInitialized) {
                            fragmentIdSeq++;
                            sendInitResponse(emitter, cancelled, respMsgId, reqMsgId,
                                    deepThinking, webSearch, fragmentIdSeq, "RESPONSE", contentDelta);
                            responseInitialized = true;
                            currentFragmentType = "RESPONSE";
                            appendPathSentForCurrentFragment = false;
                        } else if (!"RESPONSE".equals(currentFragmentType)) {
                            fragmentIdSeq++;
                            sendAppendFragment(emitter, cancelled, fragmentIdSeq, "RESPONSE", contentDelta);
                            currentFragmentType = "RESPONSE";
                            appendPathSentForCurrentFragment = false;
                        } else {
                            sendContentDelta(emitter, cancelled, contentDelta, appendPathSentForCurrentFragment);
                            appendPathSentForCurrentFragment = true;
                        }
                    }
                }
            }

            // 持久化已生成的正文（即使中途停止，只要有正文也保留）
            if (!fullContent.isEmpty()) {
                JSONObject assistantMsg = JSONUtil.createObj()
                        .set("role", "assistant")
                        .set("content", fullContent.toString());
                if (drugCard != null) {
                    assistantMsg.set("drugCard", drugCard);
                }
                if (quickReply != null) {
                    assistantMsg.set("quickReplyQuestion", quickReply.getStr("question"));
                    assistantMsg.set("quickReplies", quickReply.getJSONArray("options"));
                }
                messages.add(assistantMsg);
                // 在原历史 JSON 后追加本轮问答，保留历史消息上的 drugCard / quickReplies 扩展字段
                JSONArray msgArray = StringUtils.hasText(session.getMessages())
                        ? JSONUtil.parseArray(session.getMessages())
                        : JSONUtil.createArray();
                msgArray.put(JSONUtil.createObj()
                        .set("role", "user")
                        .set("content", messages.get(messages.size() - 2).getStr("content")));
                msgArray.put(assistantMsg);
                session.setMessages(msgArray.toString());
                session.setUpdatedAt(LocalDateTime.now());
                sessionMapper.updateById(session);
                evictSessionsCache(session.getUserId());

                redisUtil.increment(rateKey);
                if (rateCountBefore == null) {
                    redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
                }
            }

            if (cancelled.get()) return;

            // 工作流收尾钩子（如健康知识追问的 quick_reply），在结束批次事件之前触发
            if (afterFinish != null) {
                try {
                    afterFinish.run();
                } catch (Exception e) {
                    log.warn("工作流收尾钩子执行失败: {}", e.getMessage());
                }
            }

            // 结束批次事件（对齐 DeepSeek 协议）
            JSONArray batch = JSONUtil.createArray()
                    .put(JSONUtil.createObj().set("p", "accumulated_token_usage").set("v", totalTokens))
                    .put(JSONUtil.createObj().set("p", "quasi_status").set("v", "FINISHED"));
            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("p", "response")
                    .set("o", "BATCH")
                    .set("v", batch)
                    .toString());

            double endSec = System.currentTimeMillis() / 1000.0;
            sendEvent(emitter, cancelled, "update_chat_status", JSONUtil.createObj()
                    .set("generated_at", endSec)
                    .set("mute", JSONUtil.createObj())
                    .set("quotas", JSONUtil.createArray())
                    .toString());

            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("p", "response/status")
                    .set("o", "SET")
                    .set("v", "FINISHED")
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
                log.error("DeepSeek 流式输出异常: {}", e.getMessage(), e);
                sendErrorAndClose(emitter, cancelled, "AI 服务异常：" + e.getMessage());
            }
        }
    }

    private void sendInitResponse(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            int respMsgId,
            int reqMsgId,
            boolean deepThinking,
            boolean webSearch,
            int fragmentId,
            String fragmentType,
            String firstContent
    ) throws Exception {
        JSONObject frag = JSONUtil.createObj()
                .set("id", fragmentId)
                .set("type", fragmentType)
                .set("content", firstContent)
                .set("references", JSONUtil.createArray())
                .set("stage_id", fragmentId);
        JSONObject responseObj = JSONUtil.createObj()
                .set("message_id", respMsgId)
                .set("parent_id", reqMsgId)
                .set("model", aiProperties.getDeepseekModel())
                .set("role", "ASSISTANT")
                .set("thinking_enabled", deepThinking)
                .set("status", "WIP")
                .set("accumulated_token_usage", 0)
                .set("inserted_at", System.currentTimeMillis() / 1000.0)
                .set("search_enabled", webSearch)
                .set("fragments", JSONUtil.createArray().put(frag))
                .set("conversation_mode", "DEFAULT");
        sendData(emitter, cancelled, JSONUtil.createObj()
                .set("v", JSONUtil.createObj().set("response", responseObj))
                .toString());
    }

    private void sendAppendFragment(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            int fragmentId,
            String fragmentType,
            String firstContent
    ) throws Exception {
        JSONObject frag = JSONUtil.createObj()
                .set("id", fragmentId)
                .set("type", fragmentType)
                .set("content", firstContent)
                .set("references", JSONUtil.createArray())
                .set("stage_id", fragmentId);
        sendData(emitter, cancelled, JSONUtil.createObj()
                .set("p", "response/fragments")
                .set("o", "APPEND")
                .set("v", JSONUtil.createArray().put(frag))
                .toString());
    }

    private void sendContentDelta(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            String delta,
            boolean alreadySentPath
    ) throws Exception {
        JSONObject obj = alreadySentPath
                ? JSONUtil.createObj().set("v", delta)
                : JSONUtil.createObj()
                        .set("p", "response/fragments/-1/content")
                        .set("o", "APPEND")
                        .set("v", delta);
        sendData(emitter, cancelled, obj.toString());
    }

    private void sendEvent(SseEmitter emitter, AtomicBoolean cancelled, String name, String json) throws Exception {
        if (cancelled.get()) return;
        emitter.send(SseEmitter.event().name(name).data(json));
    }

    private void sendData(SseEmitter emitter, AtomicBoolean cancelled, String json) throws Exception {
        if (cancelled.get()) return;
        emitter.send(SseEmitter.event().data(json));
    }

    private boolean isOfficialDeepSeek() {
        String baseUrl = aiProperties.getDeepseekBaseUrl();
        return baseUrl != null && baseUrl.contains("api.deepseek.com");
    }

    /**
     * 组装 Chat Completions 请求体，真正落实力度可控的深度思考与联网搜索开关。
     */
    private JSONObject buildChatRequestBody(
            List<JSONObject> messages,
            boolean deepThinking,
            boolean webSearch,
            boolean stream
    ) {
        String baseModel = aiProperties.getDeepseekModel();
        String model = resolveModel(baseModel, deepThinking);

        JSONObject body = JSONUtil.createObj();
        body.set("model", model);
        body.set("messages", messages);
        body.set("stream", stream);

        // deepseek-reasoner 不接受 temperature；其余模型正常传温度
        if (!"deepseek-reasoner".equalsIgnoreCase(model)) {
            body.set("temperature", aiProperties.getChatTemperature());
        }

        // 显式控制 thinking 开关（deepseek-flash / deepseek-chat / 兼容思考模型均支持）
        if (!"deepseek-reasoner".equalsIgnoreCase(model)) {
            body.set("thinking", JSONUtil.createObj().set("type", deepThinking ? "enabled" : "disabled"));
        }

        // 非官方（如百炼兼容态）通过 enable_search 触发内置联网；官方走 /v1/tools/search 注入上下文
        if (webSearch && !isOfficialDeepSeek()) {
            body.set("enable_search", true);
        }
        return body;
    }

    private String resolveModel(String baseModel, boolean deepThinking) {
        if (!deepThinking) {
            return baseModel;
        }
        String customReasoner = aiProperties.getDeepseekReasonerModel();
        if (StringUtils.hasText(customReasoner)) {
            return customReasoner.trim();
        }
        if ("deepseek-chat".equalsIgnoreCase(baseModel)) {
            return "deepseek-reasoner";
        }
        return baseModel;
    }

    /**
     * 官方 DeepSeek 开启联网搜索时，先调 /v1/tools/search 抓取网页摘要，作为 system 上下文注入。
     */
    private void appendWebSearchContext(List<JSONObject> messages, String userQuery) {
        try {
            List<WebSearchHitVO> hits = deepSeekMedicineClient.search(userQuery, userQuery);
            if (hits == null || hits.isEmpty()) return;

            StringBuilder sb = new StringBuilder("以下是针对用户问题实时联网检索到的参考资料，请优先结合这些信息作答，并注明信息来源：\n");
            int limit = Math.min(hits.size(), 5);
            for (int i = 0; i < limit; i++) {
                WebSearchHitVO h = hits.get(i);
                sb.append("[").append(i + 1).append("] ")
                        .append(h.getTitle() == null ? "" : h.getTitle());
                if (StringUtils.hasText(h.getSiteName())) {
                    sb.append("（").append(h.getSiteName()).append("）");
                }
                if (StringUtils.hasText(h.getDate())) {
                    sb.append(" ").append(h.getDate());
                }
                sb.append("\n");
                String snippet = StringUtils.hasText(h.getSummary()) ? h.getSummary() : h.getSnippet();
                if (StringUtils.hasText(snippet)) {
                    sb.append(snippet).append("\n");
                }
            }
            messages.add(JSONUtil.createObj().set("role", "system").set("content", sb.toString()));
        } catch (Exception e) {
            // 联网搜索失败时降级继续回答，不中断整轮对话
            log.warn("对话联网搜索降级（{}）: {}", userQuery, e.getMessage());
        }
    }

    private void sendErrorAndClose(SseEmitter emitter, AtomicBoolean cancelled, String message) {
        try {
            if (!cancelled.get()) {
                sendEvent(emitter, cancelled, "error", JSONUtil.createObj().set("message", message).toString());
                sendEvent(emitter, cancelled, "close", JSONUtil.createObj()
                        .set("click_behavior", "none")
                        .set("auto_resume", false)
                        .toString());
                emitter.complete();
            }
        } catch (Exception ignore) {
        }
    }

    @Override
    public AiChatResponse checkReminder(String userId, Long reminderId) {
        Reminder reminder = reminderMapper.selectById(reminderId);
        if (reminder == null) {
            throw new BizException("提醒不存在");
        }

        String prompt = String.format("""
                请评估以下用药提醒计划的合理性，并返回JSON格式的建议。

                药品：%s
                提醒时间：%s
                剂量：%s
                重复模式：%s
                餐时：%s

                请严格按以下JSON格式返回（不要包含其他文字）：
                {
                  "reasonable": true或false,
                  "summary": "一句话总结",
                  "suggestedDailyFrequency": 数字,
                  "suggestedTimes": ["HH:mm", ...],
                  "suggestedDoseText": "建议剂量文本",
                  "suggestedMealTiming": "none/before/after/empty",
                  "notes": "补充说明"
                }
                """,
                reminder.getMedicineName(), reminder.getTime(), reminder.getDoseText(),
                reminder.getRepeatMode(), reminder.getMealTiming());

        AiChatSendRequest request = new AiChatSendRequest();
        request.setMessage(prompt);
        // 结构化 JSON 评估任务不走知识库，避免检索片段干扰输出格式
        request.setUseKnowledgeBase(false);
        AiChatResponse response = send(userId, request);

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .sessionId(response.getSessionId())
                .title(response.getTitle())
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    @Override
    public AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest req) {
        CheckReminderPlanRequest.PlanInfo plan = req.getPlan();
        if (plan == null) {
            throw new BizException("计划信息不能为空");
        }

        String timesStr = plan.getTimes() != null ? String.join(", ", plan.getTimes()) : "未设置";

        String prompt = String.format("""
                请评估以下用药提醒计划的合理性。

                【输入信息】
                药品：%s
                用药方式：%s
                每日次数：%s 次
                提醒时间：%s
                用量：%s
                用药与进食关系：%s
                重复规则：%s

                【输出要求】
                1. 先给出详细分析（包括：当前方案是否合理、与常规用法的对比、潜在风险、改进建议等），用通俗易懂的语言，分点阐述
                2. 分析结束后，另起一行输出一个JSON块，格式如下：
                ```json
                {"reasonable": true或false, "summary": "一句话总结", "suggestedDailyFrequency": 数字, "suggestedTimes": ["HH:mm", ...], "suggestedDoseText": "建议剂量文本", "suggestedMealTiming": "none/before/after/empty", "notes": "补充说明"}
                ```
                """,
                plan.getDrugName() != null ? plan.getDrugName() : "未命名药品",
                plan.getUsageMethodLabel() != null ? plan.getUsageMethodLabel() : "其他",
                plan.getDailyFrequency() != null ? plan.getDailyFrequency() : "1",
                timesStr,
                plan.getDoseText() != null ? plan.getDoseText() : "未设置",
                plan.getMealTimingLabel() != null ? plan.getMealTimingLabel() : "未指定",
                plan.getRepeatWeekdaysText() != null ? plan.getRepeatWeekdaysText() : "每天");

        AiChatSendRequest sendReq = new AiChatSendRequest();
        sendReq.setMessage(prompt);
        sendReq.setDeepThinking(Boolean.TRUE.equals(req.getEnableThinking()));
        sendReq.setWebSearch(Boolean.TRUE.equals(req.getEnableSearch()));
        sendReq.setUseKnowledgeBase(false);
        AiChatResponse response = send(userId, sendReq);

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .sessionId(response.getSessionId())
                .title(response.getTitle())
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    private AiChatResponse.Suggestion parseSuggestion(String content) {
        try {
            Pattern pattern = Pattern.compile("\\{[\\s\\S]*\"reasonable\"[\\s\\S]*\\}");
            Matcher matcher = pattern.matcher(content);
            if (matcher.find()) {
                JSONObject json = JSONUtil.parseObj(matcher.group());
                AiChatResponse.Suggestion.SuggestionBuilder builder = AiChatResponse.Suggestion.builder()
                        .reasonable(json.getBool("reasonable"))
                        .summary(json.getStr("summary"))
                        .suggestedDailyFrequency(json.getInt("suggestedDailyFrequency"))
                        .suggestedDoseText(json.getStr("suggestedDoseText"))
                        .suggestedMealTiming(json.getStr("suggestedMealTiming"))
                        .notes(json.getStr("notes"));
                JSONArray times = json.getJSONArray("suggestedTimes");
                if (times != null) {
                    List<String> timeList = new ArrayList<>();
                    for (int i = 0; i < times.size(); i++) {
                        timeList.add(times.getStr(i));
                    }
                    builder.suggestedTimes(timeList);
                }
                return builder.build();
            }
        } catch (Exception e) {
            log.warn("解析AI建议JSON失败: {}", e.getMessage());
        }
        return null;
    }
}
