package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.dto.response.AdminPointsWalletVO;
import com.mediwise.entity.UserPointsLog;
import com.mediwise.service.AdminPointsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分钱包：列表、流水、手工调整。
 *
 * @author mediwise
 * @date 2026/12/16
 */
@RestController
@RequestMapping("/api/admin/points")
@RequiredArgsConstructor
public class AdminPointsController {

    private final AdminPointsService adminPointsService;

    /** 用户积分列表。 */
    @GetMapping("/wallets")
    public R<List<AdminPointsWalletVO>> wallets() {
        return R.ok(adminPointsService.listWallets());
    }

    /** 指定用户流水。 */
    @GetMapping("/logs")
    public R<List<UserPointsLog>> logs(@RequestParam("userId") String userId) {
        return R.ok(adminPointsService.listLogs(userId));
    }

    /** 手工增减积分。 */
    @PostMapping("/adjust")
    public R<Void> adjust(@RequestBody Map<String, Object> body) {
        adminPointsService.adjust(body);
        return R.ok();
    }
}
