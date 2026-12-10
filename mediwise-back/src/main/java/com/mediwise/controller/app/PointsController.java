package com.mediwise.controller.app;

/**
 * App 积分钱包，前缀 {@code /api/app/points}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.entity.UserPointsLog;
import com.mediwise.entity.UserPointsWallet;
import com.mediwise.service.PointsService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/app/points")
@RequiredArgsConstructor
public class PointsController {

    private final PointsService pointsService;

    @GetMapping("/wallet")
    public R<UserPointsWallet> wallet(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(pointsService.getWallet(userId));
    }

    @GetMapping("/logs")
    public R<List<UserPointsLog>> logs(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(pointsService.getLogs(userId));
    }
}