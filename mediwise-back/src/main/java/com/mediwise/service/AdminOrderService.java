package com.mediwise.service;

import com.mediwise.entity.MallOrder;

import java.util.List;

/**
 * 管理端积分商城订单服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminOrderService {

    /**
     * 全部订单，按创建时间倒序。
     *
     * @return 订单列表
     */
    List<MallOrder> list();

    /**
     * 将订单推进到下一履约状态（与用户端 advance 同源逻辑）。
     *
     * @param orderId 业务订单号 order_id
     */
    void advance(String orderId);
}