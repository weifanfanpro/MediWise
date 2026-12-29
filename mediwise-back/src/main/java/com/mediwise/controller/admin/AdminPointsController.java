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
 * <p>统一前缀 {@code /api/admin/points}。</p>
 *
 * @author mediwise
 * @date 2026/12/16
 */
@RestController
@RequestMapping("/api/admin/points")
@RequiredArgsConstructor
public class AdminPointsController {

    /** 管理端积分钱包查询与手工调整服务 */
    private final AdminPointsService adminPointsService;

    /**
     * 用户积分列表。
     *
     * @return 全部用户的积分钱包视图列表，未开通钱包的用户余额按 0 返回
     */
    @GetMapping("/wallets")
    public R<List<AdminPointsWalletVO>> wallets() {
        return R.ok(adminPointsService.listWallets());
    }

    /**
     * 指定用户流水。
     *
     * @param userId 查询参数：目标用户主键
     * @return 该用户的积分变动流水，按时间倒序
     * @throws com.mediwise.common.exception.BizException userId 为空或对应用户不存在时抛出
     */
    @GetMapping("/logs")
    public R<List<UserPointsLog>> logs(@RequestParam("userId") String userId) {
        return R.ok(adminPointsService.listLogs(userId));
    }

    /**
     * 手工增减积分（来源记为 {@code admin_adjust} 并写入流水）。
     *
     * @param body 请求体：{@code userId}（用户主键）、{@code points}（非 0 整数，正数加分、负数扣分）、{@code reason}（调整原因，必填）
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException userId 缺失或用户不存在、points 非法或为 0、缺少调整原因、扣分时余额不足时抛出
     */
    @PostMapping("/adjust")
    public R<Void> adjust(@RequestBody Map<String, Object> body) {
        adminPointsService.adjust(body);
        return R.ok();
    }
}
