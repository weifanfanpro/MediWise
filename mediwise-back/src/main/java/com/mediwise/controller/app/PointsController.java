package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;
import com.mediwise.service.PointsService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * App 积分钱包，前缀 {@code /api/app/points}。
 * <p>需登录态，仅可查询当前用户本人的钱包与流水。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/points")
@RequiredArgsConstructor
public class PointsController {

    /** 用户积分钱包与流水服务 */
    private final PointsService pointsService;

    /**
     * 查询当前用户的积分钱包（不存在时由 Service 初始化/返回默认钱包）。
     *
     * @param request 当前请求
     * @return 当前用户的积分钱包实体（含余额 {@code pointsBalance} 等）
     */
    @GetMapping("/wallet")
    public R<UserPointsWallet> wallet(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(pointsService.getWallet(userId));
    }

    /**
     * 查询当前用户的积分收支流水。
     *
     * @param request 当前请求
     * @return 积分流水列表（含变动类型 type、变动值 delta、来源 source 与时间）
     */
    @GetMapping("/logs")
    public R<List<UserPointsLog>> logs(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(pointsService.getLogs(userId));
    }
}
