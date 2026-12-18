package com.mediwise.controller.app;

/**
 * App AI 用药顾问，前缀 {@code /api/app/ai-chat}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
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

@Slf4j
@RestController
@RequestMapping("/api/app/ai-chat")
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService aiChatService;

    @GetMapping("/sessions")
    public R<List<AiChatSession>> sessions(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.getSessions(userId));
    }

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

    @GetMapping("/sessions/{sessionId}/messages")
    public R<java.util.Map<String, Object>> sessionMessages(HttpServletRequest request,
                                                             @PathVariable Long sessionId,
                                                             @RequestParam(defaultValue = "0") int offset,
                                                             @RequestParam(defaultValue = "20") int limit) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.getSessionMessages(userId, sessionId, offset, limit));
    }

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

    @PutMapping("/sessions/{sessionId}/title")
    public R<AiChatSession> renameSession(HttpServletRequest request,
                                          @PathVariable Long sessionId,
                                          @Valid @RequestBody RenameAiChatSessionRequest body) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.renameSession(userId, sessionId, body.getTitle()));
    }

    /**
     * 发送对话消息（SSE 流式，DeepSeek 协议格式）。
     * <p>非流式 /send 已废弃：AI 咨询统一走工作流 + SSE，保证路由行为一致。</p>
     */
    @PostMapping(value = "/send-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendStream(HttpServletRequest request,
                                 @Valid @RequestBody AiChatSendRequest sendRequest) {
        String userId = CurrentUser.id(request);
        return aiChatService.sendStream(userId, sendRequest);
    }

    @PostMapping("/check-reminder")
    public R<AiChatResponse> checkReminder(HttpServletRequest request,
                                            @RequestParam Long reminderId) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.checkReminder(userId, reminderId));
    }

    @PostMapping("/check-reminder-plan")
    public R<AiChatResponse> checkReminderPlan(HttpServletRequest request,
                                                 @RequestBody CheckReminderPlanRequest planRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(aiChatService.checkReminderPlan(userId, planRequest));
    }
}