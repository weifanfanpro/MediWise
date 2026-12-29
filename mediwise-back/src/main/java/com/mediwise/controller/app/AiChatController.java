package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.request.RenameAiChatSessionRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.service.AiChatService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * App AI 用药顾问，前缀 {@code /api/app/ai-chat}。
 * <p>需登录态（JWT 拦截器鉴权）；会话数据按当前登录用户隔离，对话回答统一走意图工作流并以 SSE 流式输出。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@RestController
@RequestMapping("/api/app/ai-chat")
@RequiredArgsConstructor
public class AiChatController {

    /** AI 对话与会话管理服务 */
    private final AiChatService aiChatService;

    /**
     * 查询当前登录用户的 AI 会话列表。
     *
     * @param request 当前 HTTP 请求
     * @return 当前用户的会话列表
     */
    @GetMapping("/sessions")
    public R<List<AiChatSession>> sessions(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.getSessions(userId));
    }

    /**
     * 查询会话详情（含历史消息），带会话归属校验；异常先记录日志再原样抛出。
     *
     * @param request   当前 HTTP 请求
     * @param sessionId 路径参数：会话主键
     * @return 会话实体（含历史消息）
     */
    @GetMapping("/sessions/{sessionId}")
    public R<AiChatSession> sessionDetail(HttpServletRequest request, @PathVariable Long sessionId) {
        String userId = CurrentUser.id(request);
        log.info("sessionDetail: userId={}, sessionId={}", userId, sessionId);
        try {
            return R.ok(aiChatService.getSessionDetail(userId, sessionId));
        } catch (Exception e) {
            log.error("sessionDetail error", e);
            throw e;
        }
    }

    /**
     * 分页读取会话历史消息：从最新往前按偏移取数，返回页内按时间正序排列。
     *
     * @param request   当前 HTTP 请求
     * @param sessionId 路径参数：会话主键
     * @param offset    查询参数：从最新一条算起的偏移条数，默认 0
     * @param limit     查询参数：本页拉取条数，默认 20
     * @return {@code data} 含 {@code messages}（页内正序消息列表）、{@code total}、{@code hasMore}（是否还有更早消息）
     */
    @GetMapping("/sessions/{sessionId}/messages")
    public R<java.util.Map<String, Object>> sessionMessages(HttpServletRequest request,
                                                             @PathVariable Long sessionId,
                                                             @RequestParam(defaultValue = "0") int offset,
                                                             @RequestParam(defaultValue = "20") int limit) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.getSessionMessages(userId, sessionId, offset, limit));
    }

    /**
     * 删除指定会话及其关联数据（校验会话归属本人）；异常先记录日志再原样抛出。
     *
     * @param request   当前 HTTP 请求
     * @param sessionId 路径参数：会话主键
     * @return 空成功响应
     */
    @DeleteMapping("/sessions/{sessionId}")
    public R<Void> deleteSession(HttpServletRequest request, @PathVariable Long sessionId) {
        String userId = CurrentUser.id(request);
        log.info("deleteSession: userId={}, sessionId={}", userId, sessionId);
        try {
            aiChatService.deleteSession(userId, sessionId);
            return R.ok();
        } catch (Exception e) {
            log.error("deleteSession error", e);
            throw e;
        }
    }

    /**
     * 重命名会话标题。
     *
     * @param request   当前 HTTP 请求
     * @param sessionId 路径参数：会话主键
     * @param body      请求体：含非空 {@code title} 新标题（经 {@code @Valid} 校验）
     * @return 更新后的会话摘要
     */
    @PutMapping("/sessions/{sessionId}/title")
    public R<AiChatSession> renameSession(HttpServletRequest request,
                                          @PathVariable Long sessionId,
                                          @Valid @RequestBody RenameAiChatSessionRequest body) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.renameSession(userId, sessionId, body.getTitle()));
    }

    /**
     * 发送对话消息（SSE 流式，DeepSeek 协议格式）。
     * <p>非流式 /send 已废弃：AI 咨询统一走工作流 + SSE，保证路由行为一致。
     * 请求体可携带药名、药品库 ID、药箱 ID 或知识库开关，服务端负责限流、意图路由、模型调用与消息持久化。</p>
     *
     * @param request     当前 HTTP 请求
     * @param sendRequest 发送参数（经 {@code @Valid} 校验）
     * @return SSE 发射器（Content-Type 为 {@code text/event-stream}），由客户端持续接收流式分片与结束事件
     */
    @PostMapping(value = "/send-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendStream(HttpServletRequest request,
                                 @Valid @RequestBody AiChatSendRequest sendRequest) {
        String userId = CurrentUser.id(request);
        return aiChatService.sendStream(userId, sendRequest);
    }

    /**
     * 针对单条已存在的用药提醒做 AI 合理性复查。
     *
     * @param request    当前 HTTP 请求
     * @param reminderId 查询参数：提醒主键
     * @return AI 复查结论（含文案与建议结构）
     */
    @PostMapping("/check-reminder")
    public R<AiChatResponse> checkReminder(HttpServletRequest request,
                                            @RequestParam Long reminderId) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.checkReminder(userId, reminderId));
    }

    /**
     * 针对尚未落库的提醒计划参数做 AI 合理性复查。
     *
     * @param request     当前 HTTP 请求
     * @param planRequest 请求体：提醒计划参数（药品、剂量、时间、频次等）
     * @return AI 复查结论
     */
    @PostMapping("/check-reminder-plan")
    public R<AiChatResponse> checkReminderPlan(HttpServletRequest request,
                                                 @RequestBody CheckReminderPlanRequest planRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.checkReminderPlan(userId, planRequest));
    }
}
