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

    /** 商城订单 Mapper。 */
    private final MallOrderMapper orderMapper;

    /** 商城业务服务，复用用户端订单状态推进逻辑。 */
    private final MallService mallService;

    /**
     * {@inheritDoc}
     * <p>实现：查询全部订单，按 created_at 倒序排列。</p>
     */
    @Override
    public List<MallOrder> list() {
        return orderMapper.selectList(
                new LambdaQueryWrapper<MallOrder>()
                        .orderByDesc(MallOrder::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：订单不存在时静默返回，与原管理端接口一致；存在时调用 MallService 推进状态并追加状态时间线。</p>
     *
     * @param orderId 业务订单号 order_id
     * @throws com.mediwise.common.exception.BizException 订单已处于终态（无下一履约状态）时由 MallService 抛出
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