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
 * <p>统一前缀 {@code /api/admin}，面向管理后台提供汇总统计与反馈查看。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDashboardController {

    /** 管理端仪表盘统计与反馈查询服务 */
    private final AdminDashboardService adminDashboardService;

    /**
     * 查询运营汇总指标（GET /api/admin/dashboard/summary）。
     *
     * @return {@code data} 含用户数、订单数、商品数、反馈数等汇总键值对
     */
    @GetMapping("/dashboard/summary")
    public R<Map<String, Object>> summary() {
        return R.ok(adminDashboardService.summary());
    }

    /**
     * 查询用户反馈列表（GET /api/admin/feedbacks）。
     *
     * @return 用户反馈列表，按创建时间倒序排列
     */
    @GetMapping("/feedbacks")
    public R<List<UserFeedback>> feedbacks() {
        return R.ok(adminDashboardService.feedbacks());
    }
}
