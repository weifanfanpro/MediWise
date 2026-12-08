package com.mediwise.controller.app;

import com.mediwise.common.result.R;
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
        String userId = (String) request.getAttribute("userId");
        feedbackService.submit(userId, body.get("content"));
        return R.ok();
    }
}
