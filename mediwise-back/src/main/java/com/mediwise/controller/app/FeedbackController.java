package com.mediwise.controller.app;

/**
 * App 用户反馈，前缀 {@code /api/app/feedback}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.service.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/app/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final FeedbackService feedbackService;

    @PostMapping
    public R<Void> submit(HttpServletRequest request, @RequestBody Map<String, String> body) {
        String userId = CurrentUser.id(request);
        feedbackService.submit(userId, body.get("content"));
        return R.ok();
    }
}