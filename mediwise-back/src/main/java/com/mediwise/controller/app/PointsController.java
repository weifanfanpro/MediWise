package com.mediwise.controller.app;

import com.mediwise.common.result.R;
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
        String userId = (String) request.getAttribute("userId");
        return R.ok(pointsService.getWallet(userId));
    }

    @GetMapping("/logs")
    public R<List<UserPointsLog>> logs(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(pointsService.getLogs(userId));
    }
}
