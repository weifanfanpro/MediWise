package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.WeeklyMissedStat;
import com.mediwise.service.DashboardService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/app/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    public R<DashboardResponse> dashboard(HttpServletRequest request,
                                           @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getDashboard(userId, targetUserId));
    }

    @GetMapping("/missed-stats")
    public R<MissedStatsResponse> missedStats(HttpServletRequest request,
                                               @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getMissedStats(userId, targetUserId));
    }

    @GetMapping("/low-stock")
    public R<List<Map<String, Object>>> lowStock(HttpServletRequest request,
                                                   @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getLowStock(userId, targetUserId));
    }

    @GetMapping("/low-stock-summary")
    public R<Map<String, Object>> lowStockSummary(HttpServletRequest request,
                                                    @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getLowStockSummary(userId, targetUserId));
    }

    @GetMapping("/history")
    public R<List<Map<String, Object>>> history(HttpServletRequest request,
                                                  @RequestParam(required = false) String targetUserId,
                                                  @RequestParam(required = false) Integer days) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getHistory(userId, targetUserId, days));
    }

    @GetMapping("/weekly-stats")
    public R<List<WeeklyMissedStat>> weeklyStats(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getWeeklyStats(userId));
    }

    @GetMapping("/weekly-stats/{id}")
    public R<WeeklyMissedStat> weeklyStatById(HttpServletRequest request, @PathVariable String id) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(dashboardService.getWeeklyStatById(userId, id));
    }
}
