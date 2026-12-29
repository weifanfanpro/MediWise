package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MallOrder;
import com.mediwise.service.AdminOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理端积分商城订单 HTTP 入口。
 * <p>统一前缀 {@code /api/admin/orders}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    /** 管理端积分商城订单服务 */
    private final AdminOrderService adminOrderService;

    /**
     * 查询全部商城订单。
     *
     * @return 订单列表，按创建时间倒序排列
     */
    @GetMapping
    public R<List<MallOrder>> list() {
        return R.ok(adminOrderService.list());
    }

    /**
     * 将订单推进到下一履约状态：{@code created → paid → packing → shipping → delivered}。
     * <p>订单不存在时静默忽略；已到终态 {@code delivered} 时推进失败。</p>
     *
     * @param orderId 路径参数：业务订单号 {@code order_id}
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 订单已完成（已是 delivered）无法继续推进时抛出
     */
    @PostMapping("/{orderId}/advance")
    public R<Void> advance(@PathVariable String orderId) {
        adminOrderService.advance(orderId);
        return R.ok();
    }
}
