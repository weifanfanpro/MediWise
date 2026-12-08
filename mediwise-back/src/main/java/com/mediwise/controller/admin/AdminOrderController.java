package com.mediwise.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.result.R;
import com.mediwise.entity.MallOrder;
import com.mediwise.mapper.MallOrderMapper;
import com.mediwise.service.MallService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final MallOrderMapper orderMapper;
    private final MallService mallService;

    @GetMapping
    public R<List<MallOrder>> list() {
        return R.ok(orderMapper.selectList(
                new LambdaQueryWrapper<MallOrder>()
                        .orderByDesc(MallOrder::getCreatedAt)));
    }

    @PostMapping("/{orderId}/advance")
    public R<Void> advance(@PathVariable String orderId) {
        MallOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<MallOrder>()
                        .eq(MallOrder::getOrderId, orderId));
        if (order != null) {
            mallService.advanceOrder(order.getUserId(), orderId);
        }
        return R.ok();
    }
}
