package com.mediwise.service;

import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * App AI 用药顾问服务：会话管理、SSE 流式对话与提醒合理性复查。
 * <p>会话列表摘要缓存在 Redis（键前缀 {@code ai:chat:sessions:}，TTL 10 分钟）；真实对话消息存于
 * {@code conversation_messages} 表，卡片与快捷回复存于 {@code message_interactions} 表，会话主表的旧 {@code messages} 字段仅作兼容保留。
 * AI 外部调用（DeepSeek、RAG 向量检索）结果仅为辅助建议，不构成医疗诊断。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AiChatService {

    /**
     * 查询当前用户的会话摘要列表（按最近更新时间 {@code updatedAt} 倒序，不返回 {@code messages} 大字段）。
     * <p>优先读取 Redis 缓存（TTL 10 分钟），缓存反序列化失败时清除脏缓存回源数据库并回填；只查数据库摘要列。</p>
     *
     * @param userId 当前登录用户主键（仅返回该用户名下会话）
     * @return 会话摘要实体列表（{@code messages} 字段为 null），无会话时返回空列表
     */
    List<AiChatSession> getSessions(String userId);

    /**
     * 查询会话详情，强制校验会话归属当前用户。
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话自增主键（同时作为会话消息表的 sessionId）
     * @return 会话实体（含历史兼容字段 {@code messages}；完整分页消息请用 {@link #getSessionMessages} 获取）
     * @throws com.mediwise.common.exception.BizException 会话不存在或不属于当前用户（统一抛 {@code CHAT_SESSION_NOT_FOUND}，避免跨用户探测）时抛出
     */
    AiChatSession getSessionDetail(String userId, Long sessionId);

    /**
     * 分页读取会话消息：从最新一条往前按偏移量取页，页内消息按时间/序号正序排列。
     * <p>先通过会话归属校验；分页读取 {@code conversation_messages} 表并按 seq 组织，页大小在底层收敛到 1～50，负偏移按 0 处理。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @param offset    从最新一条消息往前跳过的条数（负值按 0 处理）
     * @param limit     请求的本页条数（底层限制在 1～50 之间）
     * @return 包含 {@code messages}（页内消息 JSON 数组，正序）、{@code total}（会话消息总条数）、{@code hasMore}（是否还有更旧消息）的 Map
     * @throws com.mediwise.common.exception.BizException 会话不存在或不属于当前用户（{@code CHAT_SESSION_NOT_FOUND}）时抛出
     */
    java.util.Map<String, Object> getSessionMessages(String userId, Long sessionId, int offset, int limit);

    /**
     * 删除指定会话主表记录并清除该用户的会话列表 Redis 缓存。
     * <p>边界说明：当前实现只删除 {@code ai_chat_sessions} 主表行，不级联删除 {@code conversation_messages} 中的历史消息明细。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @throws com.mediwise.common.exception.BizException 会话不存在或不属于当前用户（{@code CHAT_SESSION_NOT_FOUND}）时抛出
     */
    void deleteSession(String userId, Long sessionId);

    /**
     * 重命名当前用户的会话标题，并清除会话列表缓存。
     * <p>标题先去首尾空白，空白拒绝；长度超过 40 字符时直接截断为前 40 字符（不报错）。</p>
     *
     * @param userId    当前登录用户主键
     * @param sessionId 会话主键
     * @param title     新会话标题（允许前后空白，最长保留 40 个字符；null 视为空串）
     * @return 更新后的会话摘要实体（返回前将 {@code messages} 置为 null）
     * @throws com.mediwise.common.exception.BizException 会话不存在或不属于当前用户（{@code CHAT_SESSION_NOT_FOUND}）、标题去空白后为空（{@code TITLE_REQUIRED}）时抛出
     */
    AiChatSession renameSession(String userId, Long sessionId, String title);

    /**
     * 发送对话消息并以 SSE 流式返回模型输出（兼容 DeepSeek 流式协议格式）。
     * <p>同步阶段仅做 Redis 每日频率上限检查与已有会话归属校验（必要时新建会话，取首条消息前 20 字作标题），随后立即返回 {@link SseEmitter}；
     * 实际的工作流意图路由（异常时降级回普通 RAG/直聊）、可选向量库检索与 DeepSeek 调用均在独立线程池异步执行，
     * 流式过程中的模型或网络错误通过 SSE 错误事件推送而非同步抛出。SSE 超时不少于 120 秒。</p>
     *
     * @param userId  当前登录用户主键
     * @param request 对话请求：消息正文 message（必填）、可选 sessionId（为空新建会话）、consultMedicineId（关联药品）及深度思考/联网/知识库开关
     * @return 已启动异步流式写入的 {@link SseEmitter}
     * @throws com.mediwise.common.exception.BizException 触发每日对话频率上限（{@code REQUEST_RATE_LIMIT}）或指定会话不存在/不属于当前用户（{@code CHAT_SESSION_NOT_FOUND}）时在同步阶段抛出
     */
    SseEmitter sendStream(String userId, AiChatSendRequest request);

    /**
     * 针对已落库的单个提醒进行 AI 非流式合理性复查。
     * <p>按 reminderId 加载提醒（固定关闭深度思考与联网），调用 DeepSeek 生成 JSON 格式建议并解析出结构化 {@code suggestion}（解析失败时为 null，保留原始 content）。
     * 注意：当前实现只校验提醒是否存在，不额外校验该提醒是否属于 userId；userId 仅用于链路追踪归属。结果不落库。</p>
     *
     * @param userId     当前登录用户主键（用于调用链路与模型限流追踪归属）
     * @param reminderId 用药提醒主键（reminders.id）
     * @return 包含原始文本 {@code content} 与可空结构化建议 {@code suggestion} 的复查响应
     * @throws com.mediwise.common.exception.BizException 提醒不存在（{@code REMINDER_NOT_FOUND}）或模型调用网络异常/服务返回错误/响应体无有效内容（{@code AI_NETWORK_ERROR} / {@code AI_SERVICE_BUSY} / {@code AI_RESPONSE_INVALID}）时抛出
     */
    AiChatResponse checkReminder(String userId, Long reminderId);

    /**
     * 针对尚未落库的提醒计划参数进行 AI 非流式合理性复查。
     * <p>生成包含分点分析与 ```json 代码块的提示词调用 DeepSeek，并从回复中提取结构化 {@code suggestion}（解析失败时保留原始文本且 suggestion 为 null）；
     * 是否开启深度思考与联网搜索由请求参数决定（null 视为 false）。结果不落库。</p>
     *
     * @param userId  当前登录用户主键（用于链路追踪归属）
     * @param request 计划复查请求，其中 {@code plan} 不可为 null（含药品名、频次 times、剂量、餐时、重复规则及 enableThinking/enableSearch 开关）
     * @return 包含详细分析文本 {@code content} 与可空结构化建议 {@code suggestion} 的复查响应
     * @throws com.mediwise.common.exception.BizException {@code request.plan} 为 null（{@code PLAN_INFO_EMPTY}）或模型调用失败（{@code AI_NETWORK_ERROR} / {@code AI_SERVICE_BUSY} / {@code AI_RESPONSE_INVALID}）时抛出
     */
    AiChatResponse checkReminderPlan(String userId, CheckReminderPlanRequest request);
}
