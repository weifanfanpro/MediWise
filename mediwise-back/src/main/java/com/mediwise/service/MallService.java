package com.mediwise.service;

import com.mediwise.dto.request.CreateOrderRequest;
import com.mediwise.entity.MallOrder;
import com.mediwise.entity.MallProduct;

import java.util.List;

/**
 * App 积分商城：商品浏览与下单。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface MallService {

    /**
     * 上架商品列表。
     *
     * @return 商品列表
     */
    List<MallProduct> getProducts();

    /**
     * 商品详情。
     *
     * @param productId 商品 id
     * @return 商品
     */
    MallProduct getProductById(String productId);

    /**
     * 创建订单。
     *
     * @param userId  当前用户
     * @param request 下单参数
     * @return 订单
     */
    MallOrder createOrder(String userId, CreateOrderRequest request);

    /**
     * 当前用户订单列表。
     *
     * @param userId 当前用户
     * @return 订单列表
     */
    List<MallOrder> getOrders(String userId);

    /**
     * 订单详情。
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     * @return 订单
     */
    MallOrder getOrderById(String userId, String orderId);

    /**
     * 删除订单（未发货等可删状态）。
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     */
    void deleteOrder(String userId, String orderId);

    /**
     * 推进订单状态（用户确认收货等）。
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     */
    void advanceOrder(String userId, String orderId);
}