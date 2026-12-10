package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.UserFeedback;
import com.mediwise.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端仪表盘与运营操作 HTTP 入口。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @GetMapping("/dashboard/summary")
    public R<Map<String, Object>> summary() {
        return R.ok(adminDashboardService.summary());
    }

    @GetMapping("/feedbacks")
    public R<List<UserFeedback>> feedbacks() {
        return R.ok(adminDashboardService.feedbacks());
    }

    @PostMapping("/points/adjust")
    public R<Void> adjustPoints(@RequestBody Map<String, Object> body) {
        adminDashboardService.adjustPoints(body);
        return R.ok();
    }
}