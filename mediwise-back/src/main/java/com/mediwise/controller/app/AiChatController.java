package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.dto.request.CheckReminderPlanRequest;
import com.mediwise.dto.response.AiChatResponse;
import com.mediwise.entity.AiChatSession;
import com.mediwise.service.AiChatService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/app/ai-chat")
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService aiChatService;

    @GetMapping("/sessions")
    public R<List<AiChatSession>> sessions(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(aiChatService.getSessions(userId));
    }

    @GetMapping("/sessions/{sessionId}")
    public R<AiChatSession> sessionDetail(HttpServletRequest request, @PathVariable Long sessionId) {
        String userId = (String) request.getAttribute("userId");
        log.info("sessionDetail: userId={}, sessionId={}", userId, sessionId);
        try {
            return R.ok(aiChatService.getSessionDetail(userId, sessionId));
        } catch (Exception e) {
            log.error("sessionDetail error", e);
            throw e;
        }
    }

    @DeleteMapping("/sessions/{sessionId}")
    public R<Void> deleteSession(HttpServletRequest request, @PathVariable Long sessionId) {
        String userId = (String) request.getAttribute("userId");
        log.info("deleteSession: userId={}, sessionId={}", userId, sessionId);
        try {
            aiChatService.deleteSession(userId, sessionId);
            return R.ok();
        } catch (Exception e) {
            log.error("deleteSession error", e);
            throw e;
        }
    }

    @PostMapping("/send")
    public R<AiChatResponse> send(HttpServletRequest request,
                                   @Valid @RequestBody AiChatSendRequest sendRequest) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(aiChatService.send(userId, sendRequest));
    }

    @PostMapping("/check-reminder")
    public R<AiChatResponse> checkReminder(HttpServletRequest request,
                                            @RequestParam Long reminderId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(aiChatService.checkReminder(userId, reminderId));
    }

    @PostMapping("/check-reminder-plan")
    public R<AiChatResponse> checkReminderPlan(HttpServletRequest request,
                                                 @RequestBody CheckReminderPlanRequest planRequest) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(aiChatService.checkReminderPlan(userId, planRequest));
    }
}
