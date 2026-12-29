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
 * <p>需登录态。传 {@code targetUserId} 查看家人数据时，由 Service 校验已绑定的家人代管关系，否则只能查本人。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    /** 首页看板与依从统计服务 */
    private final DashboardService dashboardService;

    /**
     * 今日看板（今日提醒、服药进度等聚合数据）。
     *
     * @param request      当前请求，鉴权上下文含当前登录用户 ID
     * @param targetUserId 可选查询参数：家人用户 ID；为空或等于本人时查本人数据
     * @return 看板聚合数据
     */
    @GetMapping
    public R<DashboardResponse> dashboard(HttpServletRequest request,
                                           @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getDashboard(userId, targetUserId));
    }

    /**
     * 漏服 / 依从统计（近一周口径）。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID（需已建立家人绑定关系）
     * @return 漏服率、依从率等统计结果
     */
    @GetMapping("/missed-stats")
    public R<MissedStatsResponse> missedStats(HttpServletRequest request,
                                               @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getMissedStats(userId, targetUserId));
    }

    /**
     * 低库存药品列表（剩余量低于提醒阈值的药箱条目）。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID
     * @return 低库存条目键值对列表
     */
    @GetMapping("/low-stock")
    public R<List<Map<String, Object>>> lowStock(HttpServletRequest request,
                                                   @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getLowStock(userId, targetUserId));
    }

    /**
     * 低库存摘要（条数 + 重点条目预览），供首页卡片轻量展示。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID
     * @return 低库存摘要键值对（含条数与 Top N 预览）
     */
    @GetMapping("/low-stock-summary")
    public R<Map<String, Object>> lowStockSummary(HttpServletRequest request,
                                                    @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getLowStockSummary(userId, targetUserId));
    }

    /**
     * 服药打卡历史记录。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID
     * @param days         可选查询参数：回溯天数，未传时由 Service 采用默认回溯窗口
     * @return 历史打卡记录列表
     */
    @GetMapping("/history")
    public R<List<Map<String, Object>>> history(HttpServletRequest request,
                                                  @RequestParam(required = false) String targetUserId,
                                                  @RequestParam(required = false) Integer days) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getHistory(userId, targetUserId, days));
    }

    /**
     * 当前登录用户的周统计列表（不支持代查他人）。
     *
     * @param request 当前请求
     * @return 当前用户的周漏服/依从统计实体列表
     */
    @GetMapping("/weekly-stats")
    public R<List<WeeklyMissedStat>> weeklyStats(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getWeeklyStats(userId));
    }

    /**
     * 周统计详情（带归属校验，仅允许查看本人的周统计记录）。
     *
     * @param request 当前请求
     * @param id      路径参数：周统计主键
     * @return 单条周统计记录
     */
    @GetMapping("/weekly-stats/{id}")
    public R<WeeklyMissedStat> weeklyStatById(HttpServletRequest request, @PathVariable String id) {
        String userId = CurrentUser.id(request);
        return R.ok(dashboardService.getWeeklyStatById(userId, id));
    }
}
