package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MallOrder;
import com.mediwise.service.AdminOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理端积分商城订单 HTTP 入口。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    @GetMapping
    public R<List<MallOrder>> list() {
        return R.ok(adminOrderService.list());
    }

    @PostMapping("/{orderId}/advance")
    public R<Void> advance(@PathVariable String orderId) {
        adminOrderService.advance(orderId);
        return R.ok();
    }
}