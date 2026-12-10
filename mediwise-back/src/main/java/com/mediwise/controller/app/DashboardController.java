package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.WeeklyMissedStat;
import com.mediwise.service.DashboardService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * App 首页看板与统计，前缀 {@code /api/app/dashboard}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    /**
     * 今日看板。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人 id
     * @return 看板数据
     */
    @GetMapping
    public R<DashboardResponse> dashboard(HttpServletRequest request,
                                           @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getDashboard(userId, targetUserId));
    }

    /**
     * 漏服 / 依从统计。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人 id
     * @return 统计结果
     */
    @GetMapping("/missed-stats")
    public R<MissedStatsResponse> missedStats(HttpServletRequest request,
                                               @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getMissedStats(userId, targetUserId));
    }

    /**
     * 低库存药品列表。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人 id
     * @return 低库存列表
     */
    @GetMapping("/low-stock")
    public R<List<Map<String, Object>>> lowStock(HttpServletRequest request,
                                                   @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getLowStock(userId, targetUserId));
    }

    /**
     * 低库存摘要。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人 id
     * @return 摘要
     */
    @GetMapping("/low-stock-summary")
    public R<Map<String, Object>> lowStockSummary(HttpServletRequest request,
                                                    @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getLowStockSummary(userId, targetUserId));
    }

    /**
     * 服药历史。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人 id
     * @param days         回溯天数
     * @return 历史记录
     */
    @GetMapping("/history")
    public R<List<Map<String, Object>>> history(HttpServletRequest request,
                                                  @RequestParam(required = false) String targetUserId,
                                                  @RequestParam(required = false) Integer days) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getHistory(userId, targetUserId, days));
    }

    /**
     * 周统计列表。
     *
     * @param request 当前请求
     * @return 周统计
     */
    @GetMapping("/weekly-stats")
    public R<List<WeeklyMissedStat>> weeklyStats(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getWeeklyStats(userId));
    }

    /**
     * 周统计详情。
     *
     * @param request 当前请求
     * @param id      统计 id
     * @return 单条周统计
     */
    @GetMapping("/weekly-stats/{id}")
    public R<WeeklyMissedStat> weeklyStatById(HttpServletRequest request, @PathVariable String id) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getWeeklyStatById(userId, id));
    }
}