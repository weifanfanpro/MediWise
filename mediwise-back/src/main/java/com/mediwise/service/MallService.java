package com.mediwise.service;

import com.mediwise.dto.request.CreateOrderRequest;
import com.mediwise.entity.MallOrder;
import com.mediwise.entity.MallProduct;

import java.util.List;

public interface MallService {
    List<MallProduct> getProducts();
    MallProduct getProductById(String productId);
    MallOrder createOrder(String userId, CreateOrderRequest request);
    List<MallOrder> getOrders(String userId);
    MallOrder getOrderById(String userId, String orderId);
    void deleteOrder(String userId, String orderId);
    void advanceOrder(String userId, String orderId);
}
