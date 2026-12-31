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
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.REDIS_RATE_AI_CHAT;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * AI 用药顾问服务实现：会话管理、SSE 流式对话与用药提醒合理性复查。
 * <p>流式主链路优先交给 Agent 工作流分发（意图识别与板块路由），未命中板块或被放行时回退到
 * 可选知识库 RAG 增强的 DeepSeek 直聊；上游 OpenAI 兼容 SSE 被转换为前端约定的 DeepSeek 网页端事件协议。</p>
 * <p>会话消息由 {@link com.mediwise.agent.workflow.ConversationMessageService} 独立落库，
 * 会话列表摘要缓存于 Redis；对话按用户计数限流，只有成功产出正文并落库后才扣减可用次数。</p>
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

    /** SSE 流式处理线程池：缓存线程池按需复用线程，避免阻塞 Servlet 请求线程 */
    private final ExecutorService streamExecutor = Executors.newCachedThreadPool();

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
     * <p>实现：先校验会话归属，再删除会话主表记录并清除该用户的会话列表缓存；历史消息明细不在此处级联清理。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @throws BizException 会话不存在或不属于该用户时抛出（CHAT_SESSION_NOT_FOUND）
     */
    @Override
    public void deleteSession(String userId, Long sessionId) {
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !session.getUserId().equals(userId)) {
            throw new BizException(CHAT_SESSION_NOT_FOUND);
        }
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

        // 协议内消息序号按当前消息总数推算：用户消息为奇数位、助手回复紧随其后
        int existingCount = conversationMessageService.count(session.getId());

        // SSE 超时时间至少 120 秒，且比上游 HTTP 超时多预留 30 秒收尾时间
        SseEmitter emitter = new SseEmitter(Math.max(120_000L, aiProperties.getChatTimeoutMs() + 30_000L));
        // 连接完成、超时或异常任一触发都置 cancelled，阻止后台线程继续向已关闭连接写事件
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
                            userId, finalSession, request,
                            ChatWorkflowDispatcher.sseEmitter(emitter, cancelled),
                            cancelled, reqMsgId, respMsgId, finalCount);
                } catch (Exception e) {
                    // 工作流异常不直接失败整轮请求，降级回普通 RAG/直聊兜底；兜底仍注入药品安全约束，禁止裸放行编造剂量
                    log.warn("工作流分发异常，回退带安全约束的直聊流程: {}", e.getMessage(), e);
                    JSONObject safetySys = JSONUtil.createObj().set("role", "system").set("content",
                            "【用药安全约束】工作流路由暂不可用。回答中严禁编造药品具体剂量、禁忌或药物相互作用；"
                                    + "涉及药品细节时建议遵医嘱或咨询药师。若用户问题不清可简短追问确认。");
                    route = new ChatWorkflowDispatcher.RouteResult(false, null, List.of(safetySys), null);
                }
            }
            // 板块已自行推送完整流式回复（如健康知识、追问选项），直接结束不再走直聊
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
            // 意图识别提取出的药名优先于药品详情页传入的商品名，更贴近用户真实问法
            if (StringUtils.hasText(route.drugNameHint())) {
                drugNameHint = route.drugNameHint();
            }

            // 药品咨询确认后与已自行拼装健康 RAG 的板块，不再叠加默认向量检索
            // useKnowledgeBase 为 null 时默认开启 RAG
            boolean wantRag = !Boolean.FALSE.equals(request.getUseKnowledgeBase()) && !route.skipVectorRag();
            AgentRagChatService.AugmentResult rag = wantRag
                    ? agentRagChatService.tryAugment(request.getMessage(), drugNameHint)
                    : AgentRagChatService.AugmentResult.inactive();

            // system 优先级：RAG 命中后的增强提示词 > chatSystem 配置 > persona 人设兜底
            List<JSONObject> messages = new ArrayList<>();
            String fallbackSystem = StringUtils.hasText(promptProperties.getChatSystem())
                    ? promptProperties.getChatSystem()
                    : promptProperties.getPersona();
            String systemContent = rag.used() ? rag.systemPrompt() : fallbackSystem;
            messages.add(JSONUtil.createObj().set("role", "system").set("content", systemContent));

            // 仅携带最近 50 条历史，且剥离卡片/交互等 UI 字段，控制上下文长度
            JSONArray existing = conversationMessageService.modelHistory(finalSession.getId(), 50);
            for (int i = 0; i < existing.size(); i++) {
                messages.add(toModelMessage(existing.getJSONObject(i)));
            }

            // 工作流板块注入的本轮上下文（药品说明书、安全护栏、多轮澄清背景）放在历史之后、当前提问之前，
            // 避免被 50 条历史里的其它药品或旧话题盖过（对齐 LangChain4j DefaultContentInjector 末尾注入原则）
            messages.addAll(route.extraSystemMessages());

            // 指定药品咨询上下文放在历史之后、当前提问之前，强化本轮关注对象
            if (consultMedicine != null) {
                String context = String.format("用户正在咨询药品：%s\n适应症：%s\n用量：%s\n禁忌：%s",
                        consultMedicine.getTradeName(), consultMedicine.getIndication(),
                        consultMedicine.getDosageSummary(), consultMedicine.getContraindications());
                messages.add(JSONUtil.createObj().set("role", "system").set("content", context));
            }

            boolean deepThinking = Boolean.TRUE.equals(request.getDeepThinking());
            // 药品审核轨道可强制关闭联网搜索（disableWebSearch），避免外部网页摘要覆盖库内说明书结论
            boolean webSearch = Boolean.TRUE.equals(request.getWebSearch())
                    && !Boolean.TRUE.equals(route.disableWebSearch());

            // 仅官方 DeepSeek 支持 /v1/tools/search，需先检索再把摘要注入上下文；第三方兼容接口走 enable_search 参数
            if (webSearch && isOfficialDeepSeek()) {
                appendWebSearchContext(messages, request.getMessage());
            }

            messages.add(JSONUtil.createObj().set("role", "user").set("content", request.getMessage()));

            JSONObject body = buildChatRequestBody(messages, deepThinking, webSearch, true);
            if (route.temperatureOverride() != null) {
                String modelName = resolveModel(aiProperties.getDeepseekModel(), deepThinking);
                if (!"deepseek-reasoner".equalsIgnoreCase(modelName)) {
                    body.set("temperature", route.temperatureOverride());
                }
            }

            runDeepSeekStream(
                    emitter, cancelled, finalSession, messages, body,
                    deepThinking, webSearch, reqMsgId, respMsgId, rateKey, finalCount,
                    route.afterFinish(), route.drugCard(), route.quickReply(), request.getMessage()
            );
        });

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
            String persistedUserText
    ) {
        long llmStartedAt = System.currentTimeMillis();
        String llmModel = aiProperties.getDeepseekModel();
        // 仅累积正文（不含思考内容），用于最终落库与判断是否有有效回复
        StringBuilder fullContent = new StringBuilder();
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
            double nowSec = System.currentTimeMillis() / 1000.0;
            // 1. 先下发 ready + update_session 握手事件，让前端拿到 session_id 与本轮消息 ID 后再等模型输出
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

            // 上游非 2xx：读取错误响应体留档，记录失败链路追踪并向前端发送 error + close 后关闭连接
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                String errBody = new String(resp.body().readAllBytes(), StandardCharsets.UTF_8);
                log.error("DeepSeek 流式 HTTP {} : {}", resp.statusCode(), errBody);
                workflowTraceService.llm(session.getUserId(), session.getId(), llmModel,
                        System.currentTimeMillis() - llmStartedAt, 0, false, "HTTP " + resp.statusCode());
                log.error("AI 服务流式请求异常 HTTP {}", resp.statusCode());
                // 若板块已提前下发药品卡片，即使模型首包失败也保留卡片与中断说明，避免刷新后界面与数据库不一致
                persistStreamExchange(session, persistedUserText, fullContent, drugCard, quickReply,
                        exchangePersisted, rateKey, rateCountBefore);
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
                    if (payload.isEmpty() || "[DONE]".equals(payload)) {
                        if ("[DONE]".equals(payload)) break;
                        continue;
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

                    // 处理正文增量（片段切换规则同思考增量：未初始化发 response，跨类型发 fragments APPEND，同类型追加 content）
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

            workflowTraceService.llm(session.getUserId(), session.getId(), llmModel,
                    System.currentTimeMillis() - llmStartedAt, totalTokens, true, null);

            // 持久化已生成的正文（即使客户端中途停止，只要有正文也保留）
            persistStreamExchange(session, persistedUserText, fullContent, drugCard, quickReply,
                    exchangePersisted, rateKey, rateCountBefore);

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
            // 上游网络中断/超时导致异常时同样保留已输出正文（或已展示的药品卡片），保证刷新前后内容一致
            persistStreamExchange(session, persistedUserText, fullContent, drugCard, quickReply,
                    exchangePersisted, rateKey, rateCountBefore);
            // 仅非用户主动取消的服务端异常才补发错误事件；客户端断开时直接静默结束
            if (!cancelled.get()) {
                log.error("DeepSeek 流式输出异常: {}", e.getMessage(), e);
                sendErrorAndClose(emitter, cancelled, AI_STREAM_INTERRUPTED);
            }
        }
    }

    /**
     * 幂等持久化本轮流式问答（用户消息 + 已生成正文/中断说明 + 药品卡片 + 快捷追问）。
     * <p>只有实际产出非空正文才递增限流计数；若正文为空但已有药品卡片展示给用户，则落库一段明确的
     * 中断说明文案而非空正文，避免前端把空白气泡替换成通用报错后与卡片语义冲突。</p>
     *
     * @param session           当前会话
     * @param userText          用户原始提问文本
     * @param fullContent       已累计的正文内容
     * @param drugCard          药品卡片 JSON（可空）
     * @param quickReply        快捷追问 JSON（可空）
     * @param persistedFlag     幂等标记，防止正常/异常两条路径重复写入
     * @param rateKey           Redis 限流计数键
     * @param rateCountBefore   限流计数原值
     */
    private void persistStreamExchange(AiChatSession session, String userText, StringBuilder fullContent,
                                       JSONObject drugCard, JSONObject quickReply, AtomicBoolean persistedFlag,
                                       String rateKey, String rateCountBefore) {
        boolean hasText = fullContent != null && fullContent.length() > 0;
        if ((!hasText && drugCard == null) || !persistedFlag.compareAndSet(false, true)) {
            return;
        }
        try {
            String assistantText = hasText ? fullContent.toString()
                    : "药品卡片已为您展示。本轮文字解答因服务中断未完成，请稍后重试，或直接查看药品说明书卡片。";
            conversationMessageService.appendExchange(session, userText, assistantText, drugCard, quickReply);
            if (hasText) {
                redisUtil.increment(rateKey);
                if (rateCountBefore == null) {
                    redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
                }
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
     * 向当前末尾片段追加文本增量。首次追加显式携带路径 response/fragments/-1/content，
     * 后续连续追加按 DeepSeek 协议省略 p/o 仅发送 {@code {"v": delta}} 简写。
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
