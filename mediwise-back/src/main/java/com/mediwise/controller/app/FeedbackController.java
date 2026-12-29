package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.service.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * App 用户反馈，前缀 {@code /api/app/feedback}。
 * <p>需登录态；提交时自动附带提交人昵称与头像快照，供管理端反馈列表展示。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    /** 用户反馈写入服务 */
    private final FeedbackService feedbackService;

    /**
     * 提交用户意见反馈。
     *
     * @param request 当前请求，用于获取登录用户 ID
     * @param body    请求体：{@code content} 为反馈正文文本
     * @return 空成功响应
     */
    @PostMapping
    public R<Void> submit(HttpServletRequest request, @RequestBody Map<String, String> body) {
        String userId = CurrentUser.id(request);
        feedbackService.submit(userId, body.get("content"));
        return R.ok();
    }
}
