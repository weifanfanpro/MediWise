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
import dev.langchain4j.model.openai.OpenAiTokenCountEstimator;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_AI_CHAT;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * AI 用药顾问服务实现：会话管理、SSE 流式对话与用药提醒合理性复查。
 * <p>流式主链路优先交给 Agent 工作流分发（意图识别与板块路由），未命中板块或被放行时回退到
 * 可选知识库 RAG 增强的 DeepSeek 直聊；上游 OpenAI 兼容 SSE 被转换为前端约定的 DeepSeek 网页端事件协议。</p>
 * <p>会话消息由 {@link com.mediwise.agent.workflow.ConversationMessageService} 独立落库，
 * 会话列表摘要缓存于 Redis；对话按用户自然日（Asia/Shanghai 零点重置）计数限流，仅实际产出模型正文才扣减配额，固定模板卡片不计。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatServiceImpl implements AiChatService {

    /** 会话表 Mapper：会话摘要查询、详情读取、新建与重命名/删除 */
    private final AiChatSessionMapper sessionMapper;
    /** 药品库 Mapper：按 consultMedicineId 查询指定咨询药品的说明信息 */
    private final MedicineMapper medicineMapper;
    /** 用药提醒 Mapper：单条提醒复查时按主键加载提醒计划 */
    private final ReminderMapper reminderMapper;
    /** Redis 工具：会话列表摘要缓存与 AI 对话频率计数 */
    private final RedisUtil redisUtil;
    /** AI 配置：DeepSeek 地址/密钥/模型、对话温度、超时与频率上限等 */
    private final AiProperties aiProperties;
    /** Agent 提示词配置：RAG 未命中时回退使用的 chatSystem 或 persona */
    private final AgentPromptProperties promptProperties;
    /** RAG 增强服务：向量知识库检索并拼装带引用上下文的 system 提示词 */
    private final AgentRagChatService agentRagChatService;
    /** DeepSeek 客户端：官方联网搜索接口（/v1/tools/search）调用入口 */
    private final DeepSeekMedicineClient deepSeekMedicineClient;
    /** 对话工作流分发器：按意图路由到特定业务板块并产出路由结果 */
    private final ChatWorkflowDispatcher chatWorkflowDispatcher;
    /** 工作流开关配置：决定是否启用意图识别与板块分发 */
    private final WorkflowProperties workflowProperties;
    /** 会话消息存储服务：消息计数、分页、模型历史与一问一答落库（含缓存清理） */
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    /** 工作流链路追踪服务：记录大模型调用的耗时、token 用量与成败状态 */
    private final com.mediwise.agent.workflow.WorkflowTraceService workflowTraceService;

    /** 流式调用上游模型专用 HTTP 客户端：连接超时 15 秒，响应流式读取 */
    private final HttpClient streamHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    /** SSE 流式处理有界线程池（懒初始化，固定核心线程 + 有界队列 + 超时拒绝，避免并发慢流把机器线程打爆） */
    private volatile ExecutorService streamExecutor;

    /** SSE 心跳调度器（预处理与模型空闲期发送 SSE 注释帧保活，防止长思考/慢检索被代理断开连接） */
    private volatile ScheduledExecutorService heartbeatScheduler;

    /** 本地离线 token 估算器（jtokkit 纯 Java 分词器，无网络调用），用于主链路历史消息 token 预算控制 */
    private static final OpenAiTokenCountEstimator CHAT_TOKEN_ESTIMATOR = new OpenAiTokenCountEstimator("gpt-4.1");

    /** 历史会话列表缓存前缀，完整键为 ai:chat:sessions:{userId}，仅缓存摘要列（不含 messages 大字段） */
    private static final String REDIS_CHAT_SESSIONS = "ai:chat:sessions:";

    /**
     * {@inheritDoc}
     * <p>实现：优先读 Redis 摘要缓存（TTL 10 分钟）；缓存反序列化失败时删除脏缓存回源数据库。
     * 回源仅查询 id/userId/title/createdAt/updatedAt 摘要列，按 updatedAt 倒序排列并回填 10 分钟缓存。</p>
     *
     * @param userId 当前登录用户主键
     * @return 当前用户的会话摘要列表（按最近更新时间倒序，不含 messages）
     */
    @Override
    public List<AiChatSession> getSessions(String userId) {
        String cacheKey = REDIS_CHAT_SESSIONS + userId;
        String cached = redisUtil.get(cacheKey);
        if (StringUtils.hasText(cached)) {
            try {
                return JSONUtil.toList(cached, AiChatSession.class);
            } catch (Exception ignore) {
                // 缓存内容损坏或结构变更导致反序列化失败：清除后走数据库回源，不影响读请求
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

    /**
     * 删除指定用户的会话列表摘要缓存。
     *
     * @param userId 会话所属用户主键
     */
    private void evictSessionsCache(String userId) {
        redisUtil.delete(REDIS_CHAT_SESSIONS + userId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：会话不存在或不属于当前用户时统一抛会话不存在异常，避免跨用户探测会话 ID。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @return 会话实体（含 messages 等字段）
     * @throws BizException 会话不存在或不属于该用户时抛出（CHAT_SESSION_NOT_FOUND）
     */
    @Override
    public AiChatSession getSessionDetail(String userId, Long sessionId) {
        log.info("getSessionDetail: userId={}, sessionId={}", userId, sessionId);
        AiChatSession session = sessionMapper.selectById(sessionId);
        log.info("getSessionDetail: session={}", session);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException(CHAT_SESSION_NOT_FOUND);
        }
        return session;
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验会话归属，再委托 ConversationMessageService 按 seq 倒序分页并转为正序返回，
     * 页大小在底层收敛到 1～50；根据已偏移条数与本页返回数计算 hasMore。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @param offset    从最新往前跳过的消息条数（负值按 0 处理）
     * @param limit     请求页大小（底层限制在 1～50）
     * @return 包含 messages（JSON 数组）、total（总条数）、hasMore（是否还有更多）的 Map
     * @throws BizException 会话不存在或不属于该用户时抛出（CHAT_SESSION_NOT_FOUND）
     */
    @Override
    public Map<String, Object> getSessionMessages(String userId, Long sessionId, int offset, int limit) {
        getSessionDetail(userId, sessionId);
        int total = conversationMessageService.count(sessionId);
        JSONArray page = conversationMessageService.page(sessionId, offset, limit);
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("messages", page);
        result.put("total", total);
        result.put("hasMore", Math.max(0, offset) + page.size() < total);
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验会话归属，再于同一事务内删除会话主表记录及关联消息明细、UI 交互扩展，并清除会话列表缓存。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @throws BizException 会话不存在或不属于该用户时抛出（CHAT_SESSION_NOT_FOUND）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(String userId, Long sessionId) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException(CHAT_SESSION_NOT_FOUND);
        }
        // 同事务级联清理消息正文与卡片/选项扩展，不再在数据库留下已删除会话的聊天内容
        conversationMessageService.deleteSessionData(sessionId);
        sessionMapper.deleteById(sessionId);
        evictSessionsCache(userId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验会话归属；标题去首尾空白，空白抛 TITLE_REQUIRED，超过 40 字截断至前 40 字；
     * 更新标题与 updatedAt 后清除列表缓存，返回前将 messages 置空以减小响应体。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @param title     新会话标题（首尾空白会被去除，最长保留 40 字符）
     * @return 更新后的会话摘要（messages 字段置为 null）
     * @throws BizException 会话不存在、不属于该用户（CHAT_SESSION_NOT_FOUND）或标题为空（TITLE_REQUIRED）时抛出
     */
    @Override
    public AiChatSession renameSession(String userId, Long sessionId, String title) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException(CHAT_SESSION_NOT_FOUND);
        }
        String trimmed = title == null ? "" : title.trim();
        if (!StringUtils.hasText(trimmed)) {
            throw new BizException(TITLE_REQUIRED);
        }
        // 标题最长 40 字符，超出直接截断而不是报错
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

    /**
     * {@inheritDoc}
     * <p>实现：同步阶段先校验 Redis 频率计数与已有会话归属，必要时新建会话（取消息前 20 字作标题）并清列表缓存；
     * 随后立即返回带超时的 {@link SseEmitter}，在 {@code streamExecutor} 中异步执行工作流路由或 RAG 直聊，
     * 避免阻塞 Servlet 容器线程。限流计数在流结束且有正文落库后才递增。</p>
     *
     * @param userId  当前登录用户主键
     * @param request 对话请求（含消息文本、可选会话 ID、指定药品 ID、深度思考/联网/知识库开关）
     * @return 已启动异步流式写入的 SSE 发射器
     * @throws BizException 触发频率上限（REQUEST_RATE_LIMIT）或指定会话不存在/无权限（CHAT_SESSION_NOT_FOUND）时抛出
     */
    @Override
    public SseEmitter sendStream(String userId, AiChatSendRequest request) {
        String rateKey = REDIS_RATE_AI_CHAT + userId;
        String count = redisUtil.get(rateKey);
        int dailyRateLimit = Math.max(1, aiProperties.getDailyRateLimit());
        if (count != null && Integer.parseInt(count) >= dailyRateLimit) {
            throw new BizException(REQUEST_RATE_LIMIT);
        }

        AiChatSession session;
        if (request.getSessionId() != null) {
            // 复用已有会话前必须校验归属，禁止向他人会话写入消息
            session = sessionMapper.selectById(request.getSessionId());
            if (session == null || !session.getUserId().equals(userId)) {
                throw new BizException(CHAT_SESSION_NOT_FOUND);
            }
        } else {
            // 新会话标题取首条消息前 20 字；messages 字段保留空数组兼容旧表结构，真实消息走消息表
            session = new AiChatSession();
            session.setUserId(userId);
            session.setTitle(request.getMessage().substring(0, Math.min(request.getMessage().length(), 20)));
            session.setMessages("[]");
            session.setCreatedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.insert(session);
            evictSessionsCache(userId);
        }

        // 协议 message_id 与业务 seq 统一用最大 seq 基准，避免历史缺行时 count 与 max(seq) 不一致
        int baseSeq = conversationMessageService.maxSeq(session.getId());

        // SSE 超时时间至少 120 秒，且比上游 HTTP 超时多预留 30 秒收尾时间
        SseEmitter emitter = new SseEmitter(Math.max(120_000L, aiProperties.getChatTimeoutMs() + 30_000L));
        AtomicBoolean cancelled = new AtomicBoolean(false);
        emitter.onCompletion(() -> cancelled.set(true));
        emitter.onTimeout(() -> cancelled.set(true));
        emitter.onError(ex -> cancelled.set(true));

        int reqMsgId = baseSeq + 1;
        int respMsgId = baseSeq + 2;
        AiChatSession finalSession = session;
        String finalCount = count;
        ensureExecutors();

        Runnable streamTask = () -> {
            AtomicBoolean handshakeSent = new AtomicBoolean(false);
            ScheduledFuture<?> heartbeat = heartbeatScheduler.scheduleAtFixedRate(
                    () -> sendHeartbeat(emitter, cancelled), 15, 15, TimeUnit.SECONDS);
            try {
                // 1. 立即下发 ready 握手让客户端拿到新会话 id，并在后续分诊/检索/联网预处理期维持心跳
                sendImmediateHandshake(emitter, cancelled, finalSession.getId(), reqMsgId, respMsgId,
                        Boolean.TRUE.equals(request.getDeepThinking()), handshakeSent);

                // 2. Agent 工作流：意图识别 → 板块路由；handled=true 表示已完整回复
                ChatWorkflowDispatcher.RouteResult route = ChatWorkflowDispatcher.RouteResult.pass();
                if (workflowProperties.isEnabled()) {
                    try {
                        route = chatWorkflowDispatcher.dispatch(
                                userId, finalSession, request,
                                ChatWorkflowDispatcher.sseEmitter(emitter, cancelled),
                                cancelled, reqMsgId, respMsgId, finalCount);
                    } catch (Exception e) {
                        log.warn("工作流分发异常，回退带安全约束的直聊流程: {}", e.getMessage(), e);
                        JSONObject safetySys = JSONUtil.createObj().set("role", "system").set("content",
                                "【用药安全约束】工作流路由暂不可用。回答中严禁编造药品具体剂量、禁忌或药物相互作用；"
                                        + "涉及药品细节时建议遵医嘱或咨询药师。若用户问题不清可简短追问确认。");
                        route = new ChatWorkflowDispatcher.RouteResult(false, null, List.of(safetySys), null);
                    }
                }
                if (route.handled()) {
                    return;
                }

                // 3. 直聊/知识库增强：多轮指代句先结合最近提问补全检索词（参考 LangChain history-aware retriever）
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

                JSONArray historyRaw = conversationMessageService.modelHistory(finalSession.getId(), 50);
                String contextualQuery = buildStandaloneQuery(request.getMessage(), drugNameHint, historyRaw);
                boolean wantRag = !Boolean.FALSE.equals(request.getUseKnowledgeBase()) && !route.skipVectorRag();
                AgentRagChatService.AugmentResult rag = wantRag
                        ? agentRagChatService.tryAugment(contextualQuery, drugNameHint)
                        : AgentRagChatService.AugmentResult.inactive();

                List<JSONObject> messages = new ArrayList<>();
                String fallbackSystem = StringUtils.hasText(promptProperties.getChatSystem())
                        ? promptProperties.getChatSystem()
                        : promptProperties.getPersona();
                String systemContent = rag.used() ? rag.systemPrompt() : fallbackSystem;
                messages.add(JSONUtil.createObj().set("role", "system").set("content", systemContent));

                // 按 token 预算整条保留最近历史（jtokkit 离线计数，首条保证从 user 轮开始，避免上下文溢出）
                List<JSONObject> budgetedHistory = buildTokenBudgetedHistory(historyRaw,
                        aiProperties.getChatContextTokenBudget());
                messages.addAll(budgetedHistory);

                messages.addAll(route.extraSystemMessages());

                if (consultMedicine != null) {
                    String context = String.format("用户正在咨询药品：%s\n适应症：%s\n用量：%s\n禁忌：%s",
                            consultMedicine.getTradeName(), consultMedicine.getIndication(),
                            consultMedicine.getDosageSummary(), consultMedicine.getContraindications());
                    messages.add(JSONUtil.createObj().set("role", "system").set("content", context));
                }

                boolean deepThinking = Boolean.TRUE.equals(request.getDeepThinking());
                boolean webSearch = Boolean.TRUE.equals(request.getWebSearch())
                        && !Boolean.TRUE.equals(route.disableWebSearch());
                if (webSearch && isOfficialDeepSeek()) {
                    appendWebSearchContext(messages, contextualQuery, request.getMessage());
                }

                messages.add(JSONUtil.createObj().set("role", "user").set("content", request.getMessage()));

                JSONObject body = buildChatRequestBody(messages, deepThinking, webSearch, true);
                String actualModel = resolveModel(aiProperties.getDeepseekModel(), deepThinking);
                if (route.temperatureOverride() != null && !deepThinking) {
                    // 官方 DeepSeek thinking 模式下 temperature 参数无效，仅在非思考模式设置覆盖温度
                    body.set("temperature", route.temperatureOverride());
                }

                runDeepSeekStream(
                        emitter, cancelled, finalSession, messages, body,
                        deepThinking, webSearch, reqMsgId, respMsgId, rateKey, finalCount,
                        route.afterFinish(), route.drugCard(), route.quickReply(), request.getMessage(),
                        actualModel, handshakeSent
                );
            } catch (Exception e) {
                // 整段兜底：预处理、DB 读取、模型组装任何异常都必须通知客户端并关闭 SSE，绝不干等 5.5 分钟超时
                log.error("AI 流式对话处理异常: session={}, err={}", finalSession.getId(), e.getMessage(), e);
                sendErrorAndClose(emitter, cancelled, AI_SERVICE_BUSY);
            } finally {
                heartbeat.cancel(false);
            }
        };

        try {
            streamExecutor.execute(streamTask);
        } catch (RejectedExecutionException ex) {
            throw new BizException("当前咨询人数较多，请稍后再试");
        }
        return emitter;
    }

    /**
     * 读取上游 OpenAI 兼容 SSE，转换为 DeepSeek 网页端协议格式下发给前端。
     * <p>思考增量（reasoning_content）与正文增量（content）分别映射为 THINK / RESPONSE 片段；
     * 只要最终累积到非空正文就落库本轮问答并累加限流计数，即使客户端中途断开也保留已生成内容。</p>
     *
     * @param emitter         SSE 发射器
     * @param cancelled       连接取消标记（客户端断开、超时或完成时置为 true）
     * @param session         当前会话实体
     * @param messages        发送给模型的完整消息列表（末条须为当前用户提问）
     * @param body            已组装好的 Chat Completions 请求体（stream=true）
     * @param deepThinking    是否开启深度思考（决定是否解析 reasoning_content 及模型模式标识）
     * @param webSearch       是否开启联网搜索（写入协议 search_enabled 标记）
     * @param reqMsgId        本轮用户消息的协议消息 ID
     * @param respMsgId       本轮助手回复的协议消息 ID
     * @param rateKey         Redis 限流计数键
     * @param rateCountBefore 请求开始前的 Redis 计数值；为 null 表示窗口内首次计数，落库后需补设过期时间
     * @param afterFinish     工作流收尾回调（如生成 quick_reply），可为 null
     * @param drugCard        随助手回复落库的药品卡片 JSON，可为 null
     * @param quickReply      随助手回复落库的快捷追问 JSON，可为 null
     * @param persistedUserText 落库使用的用户原始消息文本（不受提示词附加资料影响）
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
            JSONObject quickReply,
            String persistedUserText,
            String actualModel,
            AtomicBoolean handshakeSent
    ) {
        long llmStartedAt = System.currentTimeMillis();
        String llmModel = StringUtils.hasText(actualModel) ? actualModel : aiProperties.getDeepseekModel();
        // 同时累积思考内容与正文：思考阶段被中止时也落库用户提问并标记中断，避免刷新后用户问题凭空消失
        StringBuilder fullContent = new StringBuilder();
        StringBuilder fullReasoning = new StringBuilder();
        boolean completedNormally = false;
        int totalTokens = 0;
        // 是否已下发首个 response 初始化帧；未初始化时首个非空增量走完整 response 对象
        boolean responseInitialized = false;
        // 当前片段类型："THINK"（思考片段）或 "RESPONSE"（正文片段）；null 表示尚未创建片段
        String currentFragmentType = null;
        // 当前片段是否已发送过带显式路径 p 的增量；同一片段后续增量可省略路径只发 {"v": ...} 简写
        boolean appendPathSentForCurrentFragment = false;
        int fragmentIdSeq = 0;
        // 本轮问答是否已落库的幂等标记：正常结束、主动断开、异常中断共用同一份保存逻辑，防重复插入
        AtomicBoolean exchangePersisted = new AtomicBoolean(false);

        try {
            // 握手已在异步入口提前发送时跳过重复 ready；直接调用路径则在此补发
            if (handshakeSent == null || handshakeSent.compareAndSet(false, true)) {
                sendImmediateHandshake(emitter, cancelled, session.getId(), reqMsgId, respMsgId, deepThinking, null);
            }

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

            // 上游非 2xx：读取错误响应体留档，记录失败链路追踪并向前端发送 error + close 后关闭连接
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                String errBody = new String(resp.body().readAllBytes(), StandardCharsets.UTF_8);
                log.error("DeepSeek 流式 HTTP {} : {}", resp.statusCode(), errBody);
                workflowTraceService.llm(session.getUserId(), session.getId(), llmModel,
                        System.currentTimeMillis() - llmStartedAt, 0, false, "HTTP " + resp.statusCode());
                log.error("AI 服务流式请求异常 HTTP {}", resp.statusCode());
                // 若板块已提前下发药品卡片，即使模型首包失败也保留卡片与中断说明，避免刷新后界面与数据库不一致
                persistStreamExchange(session, persistedUserText, fullContent, fullReasoning, drugCard, quickReply,
                        exchangePersisted, rateKey, false);
                sendErrorAndClose(emitter, cancelled, AI_SERVICE_BUSY);
                return;
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                // 逐行读取上游 SSE；一旦取消标记置位即停止拉流并关闭上游输入流
                while (!cancelled.get() && (line = reader.readLine()) != null) {
                    // 仅处理 data: 行，忽略 event:/id:/注释行及空行
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) continue;
                    if ("[DONE]".equals(payload)) {
                        completedNormally = true;
                        break;
                    }

                    JSONObject chunk;
                    try {
                        chunk = JSONUtil.parseObj(payload);
                    } catch (Exception ignore) {
                        // 非标准 JSON 帧（如部分网关的心跳内容）直接跳过，不中断整轮流
                        continue;
                    }

                    JSONObject usage = chunk.getJSONObject("usage");
                    if (usage != null && usage.containsKey("total_tokens")) {
                        totalTokens = usage.getInt("total_tokens", totalTokens);
                    }

                    // 最后一个仅含 usage 的统计帧通常没有 choices，这里无 delta 可发直接跳过
                    JSONArray choices = chunk.getJSONArray("choices");
                    if (choices == null || choices.isEmpty()) continue;
                    JSONObject delta = choices.getJSONObject(0).getJSONObject("delta");
                    if (delta == null) continue;

                    String reasoningDelta = deepThinking ? delta.getStr("reasoning_content") : null;
                    String contentDelta = delta.getStr("content");

                    // 优先处理思考增量（未开深度思考时忽略 reasoning_content）
                    if (reasoningDelta != null && !reasoningDelta.isEmpty()) {
                        fullReasoning.append(reasoningDelta);
                        if (!responseInitialized) {
                            fragmentIdSeq++;
                            sendInitResponse(emitter, cancelled, respMsgId, reqMsgId, llmModel,
                                    deepThinking, webSearch, fragmentIdSeq, "THINK", reasoningDelta);
                            responseInitialized = true;
                            currentFragmentType = "THINK";
                        } else if (!"THINK".equals(currentFragmentType)) {
                            fragmentIdSeq++;
                            sendAppendFragment(emitter, cancelled, fragmentIdSeq, "THINK", reasoningDelta);
                            currentFragmentType = "THINK";
                        } else {
                            sendContentDelta(emitter, cancelled, reasoningDelta, "THINK");
                        }
                    }

                    // 处理正文增量（每个增量帧都自描述携带类型 t 与显式 p/o，杜绝简写丢状态导致串段）
                    if (contentDelta != null && !contentDelta.isEmpty()) {
                        fullContent.append(contentDelta);
                        if (!responseInitialized) {
                            fragmentIdSeq++;
                            sendInitResponse(emitter, cancelled, respMsgId, reqMsgId, llmModel,
                                    deepThinking, webSearch, fragmentIdSeq, "RESPONSE", contentDelta);
                            responseInitialized = true;
                            currentFragmentType = "RESPONSE";
                        } else if (!"RESPONSE".equals(currentFragmentType)) {
                            fragmentIdSeq++;
                            sendAppendFragment(emitter, cancelled, fragmentIdSeq, "RESPONSE", contentDelta);
                            currentFragmentType = "RESPONSE";
                        } else {
                            sendContentDelta(emitter, cancelled, contentDelta, "RESPONSE");
                        }
                    }
                }
            }
            if (!cancelled.get()) {
                completedNormally = true;
            }

            workflowTraceService.llm(session.getUserId(), session.getId(), llmModel,
                    System.currentTimeMillis() - llmStartedAt, totalTokens, true, null);

            // 持久化已生成的正文（或思考阶段中止标记），中断时状态记为 INTERRUPTED 供前端与后续上下文区分
            persistStreamExchange(session, persistedUserText, fullContent, fullReasoning, drugCard, quickReply,
                    exchangePersisted, rateKey, completedNormally);

            // 客户端已断开或超时：正文已在上方尽量落库，后续收尾回调与协议结束帧不再下发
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

            // 依次下发状态刷新、response/status=FINISHED、会话更新时间、会话标题与 close，最后 complete 关闭 SSE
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
            workflowTraceService.llm(session.getUserId(), session.getId(), llmModel,
                    System.currentTimeMillis() - llmStartedAt, 0, false, e.getMessage());
            // 上游网络中断/超时导致异常时同样保留已输出正文（或已展示的药品卡片），状态标记为中断
            persistStreamExchange(session, persistedUserText, fullContent, fullReasoning, drugCard, quickReply,
                    exchangePersisted, rateKey, false);
            // 仅非用户主动取消的服务端异常才补发错误事件；客户端断开时直接静默结束
            if (!cancelled.get()) {
                log.error("DeepSeek 流式输出异常: {}", e.getMessage(), e);
                sendErrorAndClose(emitter, cancelled, AI_STREAM_INTERRUPTED);
            }
        }
    }

    /**
     * 幂等持久化本轮流式问答（用户消息 + 已生成正文/中断说明 + 药品卡片 + 状态标记）。
     * <p>中断或思考阶段被中止也会落库用户提问并标记 status=INTERRUPTED，防止重进后用户消息丢失或把半截答案当完整上下文；
     * 限流按 Redis 官方原子 INCR+EXPIRE Lua 脚本计数，窗口为 Asia/Shanghai 自然日，固定模板回复不计数。</p>
     */
    private void persistStreamExchange(AiChatSession session, String userText, StringBuilder fullContent,
                                       StringBuilder fullReasoning, JSONObject drugCard, JSONObject quickReply,
                                       AtomicBoolean persistedFlag, String rateKey, boolean completedNormally) {
        boolean hasText = fullContent != null && fullContent.length() > 0;
        boolean hasReasoning = fullReasoning != null && fullReasoning.length() > 0;
        if ((!hasText && drugCard == null && !hasReasoning) || !persistedFlag.compareAndSet(false, true)) {
            return;
        }
        try {
            String assistantText;
            if (hasText) {
                assistantText = fullContent.toString();
            } else if (drugCard != null && completedNormally) {
                assistantText = "药品说明卡片已为您展示（详情请查看卡片）。";
            } else {
                assistantText = "本轮回复未完成（已中断或未生成正文）。你可以重试提问，或直接查看相关药品卡片。";
            }
            String status = completedNormally ? "COMPLETE" : "INTERRUPTED";
            conversationMessageService.appendExchange(session, userText, assistantText, drugCard,
                    completedNormally ? quickReply : null, status);
            if (hasText) {
                redisUtil.incrementWithTtlSeconds(rateKey, secondsUntilMidnightSeconds());
            }
        } catch (Exception ex) {
            log.warn("流式问答落库失败: session={}, err={}", session.getId(), ex.getMessage());
        }
    }

    /**
     * 下发 DeepSeek 协议的首个完整 response 初始化帧（包含 message_id、parent_id、model、状态 WIP 及首个 fragment）。
     *
     * @param emitter       SSE 发射器
     * @param cancelled     连接取消标记；为 true 时不发送
     * @param respMsgId     助手回复消息 ID
     * @param reqMsgId      父级（用户提问）消息 ID
     * @param deepThinking  是否开启深度思考（映射 thinking_enabled）
     * @param webSearch     是否开启联网搜索（映射 search_enabled）
     * @param fragmentId    首个片段 ID
     * @param fragmentType  片段类型（THINK 或 RESPONSE）
     * @param firstContent  片段的首批文本内容
     * @throws Exception 向客户端写入 SSE 事件失败时抛出
     */
    private void sendInitResponse(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            int respMsgId,
            int reqMsgId,
            String model,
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
                .set("model", StringUtils.hasText(model) ? model : aiProperties.getDeepseekModel())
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

    /**
     * 当思考与正文类型发生切换时，通过 JSON Patch 语义（p=response/fragments, o=APPEND）追加一个新片段。
     *
     * @param emitter       SSE 发射器
     * @param cancelled     连接取消标记；为 true 时不发送
     * @param fragmentId    新片段 ID
     * @param fragmentType  新片段类型（THINK 或 RESPONSE）
     * @param firstContent  新片段的首批文本内容
     * @throws Exception 向客户端写入 SSE 事件失败时抛出
     */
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

    /**
     * 向当前末尾片段追加文本增量：每帧显式携带 {@code p}、{@code o="APPEND"} 与片段类型字段 {@code t}（THINK/RESPONSE），
     * 不再发送依赖跨帧状态的 {@code {"v":...}} 简写，任何单帧丢失都不会把正文拼进思考区；旧版客户端忽略多余字段 t 仍兼容。
     *
     * @param emitter        SSE 发射器
     * @param cancelled      连接取消标记；为 true 时不发送
     * @param delta          本次增量文本
     * @param alreadySentPath 当前片段是否已发送过显式路径（true 时使用简写格式）
     * @throws Exception 向客户端写入 SSE 事件失败时抛出
     */
    private void sendContentDelta(
            SseEmitter emitter,
            AtomicBoolean cancelled,
            String delta,
            String fragmentType
    ) throws Exception {
        JSONObject obj = JSONUtil.createObj()
                .set("p", "response/fragments/-1/content")
                .set("o", "APPEND")
                .set("t", fragmentType)
                .set("v", delta);
        sendData(emitter, cancelled, obj.toString());
    }

    /**
     * 发送带事件名（event: name）的命名 SSE 事件；连接已取消时静默跳过。
     *
     * @param emitter   SSE 发射器
     * @param cancelled 连接取消标记
     * @param name      SSE 事件名（如 ready、update_session、title、close、error）
     * @param json      事件数据 JSON 字符串
     * @throws Exception 向客户端写入 SSE 事件失败时抛出
     */
    private void sendEvent(SseEmitter emitter, AtomicBoolean cancelled, String name, String json) throws Exception {
        if (cancelled.get()) return;
        emitter.send(SseEmitter.event().name(name).data(json));
    }

    /**
     * 发送不带事件名的默认 message 类型 SSE 数据帧（用于 DeepSeek JSON Patch 增量协议）；连接已取消时静默跳过。
     *
     * @param emitter   SSE 发射器
     * @param cancelled 连接取消标记
     * @param json      帧数据 JSON 字符串
     * @throws Exception 向客户端写入 SSE 事件失败时抛出
     */
    private void sendData(SseEmitter emitter, AtomicBoolean cancelled, String json) throws Exception {
        if (cancelled.get()) return;
        emitter.send(SseEmitter.event().data(json));
    }

    /**
     * 历史消息转模型消息：仅保留 role/content，UI 扩展字段（卡片、选项等）一律不下发。
     *
     * @param raw 会话消息原始 JSON 对象
     * @return 仅包含 role 与 content 两个字段的模型消息对象
     */
    private JSONObject toModelMessage(JSONObject raw) {
        return JSONUtil.createObj()
                .set("role", raw.getStr("role"))
                .set("content", raw.getStr("content"));
    }

    /**
     * 判断当前配置的 DeepSeek 基础地址是否指向官方域名（api.deepseek.com）。
     * 官方地址走独立 /v1/tools/search 联网检索注入，非官方兼容地址走请求体 enable_search 参数。
     *
     * @return 基础地址非空且包含 api.deepseek.com 时返回 true
     */
    private boolean isOfficialDeepSeek() {
        String baseUrl = aiProperties.getDeepseekBaseUrl();
        return baseUrl != null && baseUrl.contains("api.deepseek.com");
    }

    /**
     * 组装 Chat Completions 请求体，落实模型选型、深度思考与联网搜索开关。
     * <p>deepseek-reasoner 模型不支持 temperature 与显式 thinking 参数，因此二者均跳过；
     * 非官方兼容端点的联网搜索通过 enable_search=true 传给上游。</p>
     *
     * @param messages     已拼装好的对话消息列表
     * @param deepThinking 是否开启深度思考
     * @param webSearch    是否开启联网搜索
     * @param stream       是否请求流式响应（SSE 对话传 true，提醒复查一次性调用传 false）
     * @return Chat Completions 请求体 JSON 对象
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

        // 显式控制 thinking 开关（DeepSeek 官方省略 thinking 时默认开启思考模式，必须显式传 disabled）
        if (!"deepseek-reasoner".equalsIgnoreCase(model)) {
            body.set("thinking", JSONUtil.createObj().set("type", deepThinking ? "enabled" : "disabled"));
        }
        Integer maxTokens = aiProperties.getChatMaxTokens();
        if (maxTokens != null && maxTokens > 0) {
            body.set("max_tokens", maxTokens);
        }

        // 非官方（如百炼兼容态）通过 enable_search 触发内置联网；官方走 /v1/tools/search 注入上下文
        if (webSearch && !isOfficialDeepSeek()) {
            body.set("enable_search", true);
        }
        return body;
    }

    /**
     * 按深度思考开关解析实际调用的模型名。
     * <p>未开启深度思考时返回基础模型；开启时优先用配置的 deepseekReasonerModel，
     * 未配置且基础模型为 deepseek-chat 时映射为官方 deepseek-reasoner，其余自定义模型保持原名并依赖 thinking 参数控制。</p>
     *
     * @param baseModel    配置的基础模型名
     * @param deepThinking 是否开启深度思考
     * @return 最终请求使用的模型名
     */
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
     * <p>最多取前 5 条检索结果，摘要优先取 summary、缺失时回退 snippet；检索异常或无结果时仅记日志降级，
     * 不向 messages 追加联网上下文，保证主对话流程继续。</p>
     *
     * @param messages  待追加 system 上下文的消息列表（原地修改）
     * @param userQuery 联网检索关键词（取用户当前提问）
     */
    private void appendWebSearchContext(List<JSONObject> messages, String userQuery) {
        appendWebSearchContext(messages, userQuery, userQuery);
    }

    /**
     * 带上下文改写的联网搜索注入：query 用结合上下文消解指代后的独立检索词，ori_question 保留用户原话供搜索引擎理解原意。
     *
     * @param messages          消息列表（原地追加）
     * @param searchQuery       消歧改写后的检索关键词
     * @param originalQuestion  用户原始提问
     */
    private void appendWebSearchContext(List<JSONObject> messages, String searchQuery, String originalQuestion) {
        try {
            List<WebSearchHitVO> hits = deepSeekMedicineClient.search(searchQuery, originalQuestion);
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
            log.warn("对话联网搜索降级（{}）: {}", searchQuery, e.getMessage());
        }
    }

    /**
     * 懒初始化有界流式线程池与心跳调度器（单元测试直接 new 服务时也可正常工作，无需 Spring PostConstruct）。
     * 线程池大小取 {@code chatStreamMaxPoolSize}（默认 64）、队列容量取 {@code chatStreamQueueCapacity}（默认 128）。
     */
    private synchronized void ensureExecutors() {
        if (streamExecutor == null) {
            int poolSize = Math.max(4, aiProperties.getChatStreamMaxPoolSize());
            int queueCap = Math.max(8, aiProperties.getChatStreamQueueCapacity());
            java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger();
            streamExecutor = new ThreadPoolExecutor(poolSize, poolSize, 60L, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(queueCap), r -> {
                        Thread t = new Thread(r, "ai-chat-stream-" + seq.incrementAndGet());
                        t.setDaemon(true);
                        return t;
                    }, new ThreadPoolExecutor.AbortPolicy());
        }
        if (heartbeatScheduler == null) {
            heartbeatScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "ai-chat-sse-heartbeat");
                t.setDaemon(true);
                return t;
            });
        }
    }

    /**
     * 应用关闭时优雅关闭流式工作线程池与心跳调度器，释放后台守护线程。
     */
    @PreDestroy
    public void shutdownExecutors() {
        if (streamExecutor != null) {
            streamExecutor.shutdownNow();
        }
        if (heartbeatScheduler != null) {
            heartbeatScheduler.shutdownNow();
        }
    }

    /**
     * 立即下发一次 ready + update_session 握手事件（幂等，handshakeSent 非空时用 CAS 保证只发一次）。
     */
    private void sendImmediateHandshake(SseEmitter emitter, AtomicBoolean cancelled, Long sessionId,
                                        int reqMsgId, int respMsgId, boolean deepThinking,
                                        AtomicBoolean handshakeSent) {
        if (handshakeSent != null && !handshakeSent.compareAndSet(false, true)) {
            return;
        }
        try {
            double nowSec = System.currentTimeMillis() / 1000.0;
            sendEvent(emitter, cancelled, "ready", JSONUtil.createObj()
                    .set("session_id", sessionId)
                    .set("request_message_id", reqMsgId)
                    .set("response_message_id", respMsgId)
                    .set("model_type", deepThinking ? "reasoner" : "default")
                    .toString());
            sendEvent(emitter, cancelled, "update_session", JSONUtil.createObj()
                    .set("updated_at", nowSec)
                    .toString());
        } catch (Exception ignore) {
            // 握手发送失败说明连接已断开，由 cancelled 或后续写出异常兜底
        }
    }

    /**
     * 发送 SSE 标准注释心跳帧（{@code :ping}），用于分诊/检索/联网预处理及模型长思考期保活连接；
     * 注释帧按 SSE 规范不应被客户端当作业务数据解析，App 解析器自动忽略非 data 行。
     */
    private void sendHeartbeat(SseEmitter emitter, AtomicBoolean cancelled) {
        if (cancelled.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().comment("ping"));
        } catch (Exception ignore) {
            cancelled.set(true);
        }
    }

    /**
     * 计算距下一个北京时间零点（Asia/Shanghai 自然日边界）的秒数（最小 60 秒），用于每日限流窗口自动重置。
     */
    private long secondsUntilMidnightSeconds() {
        ZoneId zone = ZoneId.of("Asia/Shanghai");
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone);
        long seconds = java.time.Duration.between(now, nextMidnight).getSeconds();
        return Math.max(60L, seconds);
    }

    /**
     * 多轮检索查询改写（轻量上下文融合，参考 LangChain history-aware retriever 的指代消解目标）：
     * 当当前提问较短或含代词/承接词（它/这个/第二个/呢/继续/价格等）时，拼接最近 1~2 条用户提问补全指代，
     * 避免向量库与搜索引擎拿「那第二个呢」这类裸短句去检索。
     *
     * @param currentMsg   用户本轮输入
     * @param drugNameHint 药名上下文提示（可空）
     * @param history      最近历史消息（不含本轮未落库提问）
     * @return 补全上下文后的独立检索查询字符串
     */
    private String buildStandaloneQuery(String currentMsg, String drugNameHint, JSONArray history) {
        String cur = currentMsg == null ? "" : currentMsg.trim();
        if (!StringUtils.hasText(cur)) {
            return cur;
        }
        boolean needsContext = cur.length() <= 16
                || containsToken(cur, "它", "这个", "那个", "这种", "他", "她", "第", "继续", "详细", "还有", "多少钱", "为什么", "副作用");
        List<String> recentUser = new ArrayList<>();
        if (history != null) {
            for (int i = history.size() - 1; i >= 0 && recentUser.size() < 2; i--) {
                JSONObject m = history.getJSONObject(i);
                if (m != null && "user".equals(m.getStr("role"))) {
                    String c = m.getStr("content");
                    if (StringUtils.hasText(c)) {
                        recentUser.add(0, c.trim());
                    }
                }
            }
        }
        StringBuilder q = new StringBuilder();
        if (needsContext && !recentUser.isEmpty()) {
            q.append(String.join("；", recentUser)).append("；");
        }
        q.append(cur);
        if (StringUtils.hasText(drugNameHint) && !q.toString().contains(drugNameHint.trim())) {
            q.append(" ").append(drugNameHint.trim());
        }
        String s = q.toString();
        return s.length() > 220 ? s.substring(s.length() - 220) : s;
    }

    /**
     * 判断字符串是否包含任一指定子串。
     */
    private boolean containsToken(String text, String... tokens) {
        for (String t : tokens) {
            if (text.contains(t)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按 token 预算从最新往旧整条挑选历史消息（参考 LangChain4j TokenWindowChatMemory「消息不可拆分」原则）：
     * 本地 jtokkit 离线精确估算 token 数，超预算时淘汰最旧消息；并保证保留下来的首条历史是 user 角色，避免出现孤立 assistant 开头。
     *
     * @param raw         原始历史数组（按时间正序，role/content）
     * @param budgetToken 历史输入 token 预算上限
     * @return 预算内、轮次完整正序的历史消息列表
     */
    private List<JSONObject> buildTokenBudgetedHistory(JSONArray raw, int budgetToken) {
        List<JSONObject> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        int budget = budgetToken > 0 ? budgetToken : 12_000;
        List<Integer> picked = new ArrayList<>();
        int used = 0;
        for (int i = raw.size() - 1; i >= 0; i--) {
            JSONObject m = raw.getJSONObject(i);
            if (m == null) {
                continue;
            }
            String content = m.getStr("content");
            if (!StringUtils.hasText(content)) {
                continue;
            }
            int est;
            try {
                est = CHAT_TOKEN_ESTIMATOR.estimateTokenCountInText(content) + 4;
            } catch (Exception e) {
                est = content.length();
            }
            if (est > budget) {
                continue;
            }
            if (used + est > budget && !picked.isEmpty()) {
                break;
            }
            picked.add(0, i);
            used += est;
        }
        // 去掉开头非 user 的半轮残留，保证对话历史从用户提问开始配对
        int startIdx = 0;
        while (startIdx < picked.size()) {
            String role = raw.getJSONObject(picked.get(startIdx)).getStr("role");
            if ("user".equals(role)) {
                break;
            }
            startIdx++;
        }
        for (int i = startIdx; i < picked.size(); i++) {
            result.add(toModelMessage(raw.getJSONObject(picked.get(i))));
        }
        return result;
    }

    /**
     * 连接尚未取消时向前端发送 error 事件与 close 事件并正常关闭 SSE；发送过程异常全部吞掉，避免二次抛错。
     *
     * @param emitter   SSE 发射器
     * @param cancelled 连接取消标记
     * @param message   面向前端展示的错误提示文案
     */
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
            // 关闭阶段的推送失败说明连接已不可用，无需再向调用方抛出
        }
    }

    /**
     * 提醒复查用的一次性模型调用：不走会话、不持久化聊天历史，流式关闭（stream=false）。
     * <p>调用结果记录 LLM 链路追踪（sessionId 传 null）；网络异常、上游 error 字段或空 message
     * 分别映射为不同 BizException 抛出，不受对话主链路降级策略影响。</p>
     *
     * @param userId       当前用户主键（仅用于链路追踪归属）
     * @param prompt       构造好的复查提示词（作为 user 消息发送）
     * @param deepThinking 是否开启深度思考（开启时解析 reasoning_content 到 reasoning 字段）
     * @param webSearch    是否开启联网搜索（官方 DeepSeek 先检索注入上下文，非官方通过 enable_search 开启）
     * @return 模型非流式回答（content、reasoning、deepThinking）
     * @throws BizException 网络调用异常（AI_NETWORK_ERROR）、上游返回业务错误（AI_SERVICE_BUSY）或响应缺少 message（AI_RESPONSE_INVALID）时抛出
     */
    private AiChatResponse analyzeReminderPrompt(String userId, String prompt, boolean deepThinking, boolean webSearch) {
        long llmStart = System.currentTimeMillis();
        List<JSONObject> messages = new ArrayList<>();
        String system = StringUtils.hasText(promptProperties.getChatSystem())
                ? promptProperties.getChatSystem()
                : promptProperties.getPersona();
        messages.add(JSONUtil.createObj().set("role", "system").set("content", system));
        if (webSearch && isOfficialDeepSeek()) {
            appendWebSearchContext(messages, prompt);
        }
        messages.add(JSONUtil.createObj().set("role", "user").set("content", prompt));
        JSONObject body = buildChatRequestBody(messages, deepThinking, webSearch, false);

        String result;
        try {
            result = HttpUtil.createPost(aiProperties.chatCompletionsUrl())
                    .header("Authorization", "Bearer " + aiProperties.getDeepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(body.toString())
                    .timeout(Math.max(30_000, aiProperties.getChatTimeoutMs()))
                    .execute()
                    .body();
        } catch (Exception e) {
            workflowTraceService.llm(userId, null, aiProperties.getDeepseekModel(),
                    System.currentTimeMillis() - llmStart, 0, false, e.getMessage());
            log.error("调用DeepSeek API网络异常: {}", e.getMessage(), e);
            throw new BizException(AI_NETWORK_ERROR);
        }

        JSONObject json = JSONUtil.parseObj(result);
        if (json.containsKey("error")) {
            String errMsg = json.getJSONObject("error").getStr("message");
            workflowTraceService.llm(userId, null, aiProperties.getDeepseekModel(),
                    System.currentTimeMillis() - llmStart, 0, false, errMsg);
            log.error("DeepSeek API返回错误: {}", errMsg);
            throw new BizException(AI_SERVICE_BUSY);
        }
        long tokens = json.getJSONObject("usage") == null ? 0
                : json.getJSONObject("usage").getLong("total_tokens", 0L);
        workflowTraceService.llm(userId, null, aiProperties.getDeepseekModel(),
                System.currentTimeMillis() - llmStart, tokens, true, null);
        JSONArray choices = json.getJSONArray("choices");
        JSONObject message = choices != null && !choices.isEmpty()
                ? choices.getJSONObject(0).getJSONObject("message") : null;
        if (message == null) {
            log.error("DeepSeek API返回空message，原始响应: {}", result);
            throw new BizException(AI_RESPONSE_INVALID);
        }
        return AiChatResponse.builder()
                .content(message.getStr("content"))
                .reasoning(deepThinking ? message.getStr("reasoning_content") : null)
                .deepThinking(deepThinking)
                .build();
    }

    /**
     * {@inheritDoc}
     * <p>实现：按 reminderId 读取提醒（不存在抛 REMINDER_NOT_FOUND），拼接要求“仅返回 JSON”的评估提示词；
     * 固定关闭深度思考与联网执行一次性非流式调用，再从文本中正则提取 Suggestion 结构化建议。</p>
     *
     * @param userId     当前登录用户主键（用于链路追踪归属）
     * @param reminderId 用药提醒主键
     * @return 包含原始文本 content 与结构化 suggestion（解析失败时为 null）的复查结果
     * @throws BizException 提醒不存在（REMINDER_NOT_FOUND）或模型调用失败（AI_NETWORK_ERROR / AI_SERVICE_BUSY / AI_RESPONSE_INVALID）时抛出
     */
    @Override
    public AiChatResponse checkReminder(String userId, Long reminderId) {
        Reminder reminder = reminderMapper.selectById(reminderId);
        if (reminder == null) {
            throw new BizException(REMINDER_NOT_FOUND);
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

        // 单条提醒复查固定不开启深度思考与联网，保证返回纯 JSON 便于稳定解析
        AiChatResponse response = analyzeReminderPrompt(userId, prompt, false, false);

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    /**
     * {@inheritDoc}
     * <p>实现：校验 plan 非空（否则抛 PLAN_INFO_EMPTY），对空字段填充“未设置/默认”文案生成可读分析提示词，
     * 要求模型先输出分点分析再附 ```json 代码块；是否深度思考与联网由请求参数控制（null 视为 false），
     * 最后从输出中提取结构化 Suggestion，解析失败时仍返回原始文本。</p>
     *
     * @param userId 当前登录用户主键（用于链路追踪归属）
     * @param req    计划参数请求（plan 内嵌套药品名、频次、时间、剂量、餐时与重复规则，enableThinking/enableSearch 控制模型能力）
     * @return 包含详细分析文本 content 与结构化 suggestion（解析失败时为 null）的复查结果
     * @throws BizException 计划参数为空（PLAN_INFO_EMPTY）或模型调用失败（AI_NETWORK_ERROR / AI_SERVICE_BUSY / AI_RESPONSE_INVALID）时抛出
     */
    @Override
    public AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest req) {
        CheckReminderPlanRequest.PlanInfo plan = req.getPlan();
        if (plan == null) {
            throw new BizException(PLAN_INFO_EMPTY);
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

        AiChatResponse response = analyzeReminderPrompt(
                userId, prompt, Boolean.TRUE.equals(req.getEnableThinking()), Boolean.TRUE.equals(req.getEnableSearch()));

        AiChatResponse.Suggestion suggestion = parseSuggestion(response.getContent());
        return AiChatResponse.builder()
                .content(response.getContent())
                .reasoning(response.getReasoning())
                .deepThinking(response.getDeepThinking())
                .suggestion(suggestion)
                .build();
    }

    /**
     * 从模型输出文本中正则匹配包含 {@code "reasonable"} 键的最外层 JSON 块并转换为结构化建议。
     * <p>兼容纯 JSON 文本与包裹 ```json 代码块/前后说明文字的输出；未匹配或解析异常时降级返回 null，
     * 不影响原始分析文本的返回。</p>
     *
     * @param content 模型返回的原始文本（允许为 null，null 时正则不匹配直接返回 null）
     * @return 结构化建议对象；未匹配到 JSON 或字段类型非法导致解析失败时返回 null
     */
    private AiChatResponse.Suggestion parseSuggestion(String content) {
        try {
            // 贪婪匹配首尾大括号，要求块内包含 reasonable 字段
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
