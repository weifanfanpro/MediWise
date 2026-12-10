package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.entity.MallOrder;
import com.mediwise.mapper.MallOrderMapper;
import com.mediwise.service.AdminOrderService;
import com.mediwise.service.MallService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 管理端积分商城订单服务实现。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AdminOrderServiceImpl implements AdminOrderService {

    private final MallOrderMapper orderMapper;
    private final MallService mallService;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<MallOrder> list() {
        return orderMapper.selectList(
                new LambdaQueryWrapper<MallOrder>()
                        .orderByDesc(MallOrder::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：订单不存在时静默返回，与原管理端接口一致。</p>
     */
    @Override
    public void advance(String orderId) {
        MallOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<MallOrder>()
                        .eq(MallOrder::getOrderId, orderId));
        if (order != null) {
            mallService.advanceOrder(order.getUserId(), orderId);
        }
    }
}