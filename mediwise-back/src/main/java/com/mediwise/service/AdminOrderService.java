package com.mediwise.service;

import com.mediwise.entity.MallOrder;

import java.util.List;

/**
 * 管理端积分商城订单服务。
 * <p>面向运营后台查询全量订单并推进履约状态；状态流转与用户端共用同一状态机：
 * {@code created} → {@code paid} → {@code packing} → {@code shipping} → {@code delivered}（终态）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminOrderService {

    /**
     * 查询平台全部商城订单（不区分用户与订单状态），按创建时间 {@code createdAt} 倒序排列，不分页。
     *
     * @return 全部订单实体列表，无订单时返回空列表
     */
    List<MallOrder> list();

    /**
     * 按业务订单号将订单推进到下一履约状态，并向 {@code statusTimeline} JSON 追加状态节点。
     * <p>与用户端 {@link MallService#advanceOrder(String, String)} 共用同一推进逻辑（不校验当前操作人角色）；
     * 订单号不存在时静默返回成功，不抛异常。</p>
     *
     * @param orderId 对外业务订单号（{@code order_id}，MO 前缀），非数据库自增主键 id
     * @throws com.mediwise.common.exception.BizException 订单已处于终态 {@code delivered} 或当前状态无法识别（{@code ORDER_ALREADY_FINISHED}）时由 MallService 抛出并回滚事务
     */
    void advance(String orderId);
}
