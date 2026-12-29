package com.mediwise.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.CreateOrderRequest;
import com.mediwise.entity.*;
import com.mediwise.mapper.*;
import com.mediwise.service.MallService;
import com.mediwise.service.PointsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

import static com.mediwise.common.constant.AppConstants.*;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * App 积分商城商品浏览与订单服务实现。
 * <p>实现：扣减积分、生成订单与明细、扣减商品库存等下单写操作在同一事务内完成。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class MallServiceImpl implements MallService {

    /** 商城商品 Mapper */
    private final MallProductMapper productMapper;
    /** 商城订单主表 Mapper */
    private final MallOrderMapper orderMapper;
    /** 商城订单明细 Mapper */
    private final MallOrderItemMapper orderItemMapper;
    /** 用户收货地址 Mapper */
    private final UserShippingAddressMapper addressMapper;
    /** 积分服务，下单时扣减积分并维护钱包余额与积分流水 */
    private final PointsService pointsService;

    /**
     * {@inheritDoc}
     * <p>实现：仅查询状态为 {@code on}（上架中）的商品，按商品主键升序排列。</p>
     *
     * @return 上架商品列表
     */
    @Override
    public List<MallProduct> getProducts() {
        return productMapper.selectList(
                new LambdaQueryWrapper<MallProduct>()
                        .eq(MallProduct::getStatus, "on")
                        .orderByAsc(MallProduct::getId));
    }

    /**
     * {@inheritDoc}
     * <p>实现：按业务商品 id（productId）精确查询，不限制上下架状态。</p>
     *
     * @param productId 商品 id
     * @return 商品实体
     * @throws BizException 商品不存在时抛出（PRODUCT_NOT_FOUND）
     */
    @Override
    public MallProduct getProductById(String productId) {
        MallProduct product = productMapper.selectOne(
                new LambdaQueryWrapper<MallProduct>()
                        .eq(MallProduct::getProductId, productId));
        if (product == null) {
            throw new BizException(PRODUCT_NOT_FOUND);
        }
        return product;
    }

    /**
     * {@inheritDoc}
     * <p>实现：校验收货地址归属当前用户；逐个校验商品为上架（{@code on}）且库存充足并汇总总积分；调用 {@link PointsService#deductPoints} 扣减积分（写积分流水并清除 Redis 余额缓存），
     * 随后生成状态为 {@code created} 的订单（保存地址快照、扣减后积分余额与初始状态时间线 JSON）、批量写入订单明细并逐条扣减商品库存；任一步失败事务整体回滚。</p>
     *
     * @param userId  当前用户
     * @param request 下单参数
     * @return 创建成功的订单实体
     * @throws BizException 收货地址不存在、商品不存在或已下架、商品库存不足、积分余额不足时抛出
     */
    @Override
    @Transactional
    public MallOrder createOrder(String userId, CreateOrderRequest request) {
        // 校验收货地址存在且属于当前下单用户，防止越权使用他人地址
        UserShippingAddress address = addressMapper.selectOne(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getAddressId, request.getAddressId())
                        .eq(UserShippingAddress::getUserId, userId));
        if (address == null) {
            throw new BizException(RECEIVE_ADDRESS_NOT_FOUND);
        }

        // 逐项校验商品上下架状态与库存，累加总积分并预组装订单明细
        int totalPoints = 0;
        List<MallOrderItem> items = new ArrayList<>();
        for (CreateOrderRequest.OrderItem reqItem : request.getItems()) {
            MallProduct product = productMapper.selectOne(
                    new LambdaQueryWrapper<MallProduct>()
                            .eq(MallProduct::getProductId, reqItem.getProductId())
                            .eq(MallProduct::getStatus, "on"));
            if (product == null) {
                throw new BizException(REDEEM_PRODUCT_UNAVAILABLE);
            }
            if (product.getStock() < reqItem.getQuantity()) {
                throw new BizException(String.format(STOCK_INSUFFICIENT_TEMPLATE, product.getName()));
            }
            totalPoints += product.getPointsPrice() * reqItem.getQuantity();

            MallOrderItem item = new MallOrderItem();
            item.setProductId(product.getProductId());
            item.setProductName(product.getName());
            item.setCoverUrl(product.getCoverUrl());
            item.setPointsPrice(product.getPointsPrice());
            item.setQuantity(reqItem.getQuantity());
            items.add(item);
        }

        // 扣减积分并记录 mallOrder 来源流水，随后读取扣减后的钱包余额用于订单快照
        pointsService.deductPoints(userId, totalPoints, "mallOrder", "");
        UserPointsWallet wallet = pointsService.getWallet(userId);

        // 业务订单号：MO 前缀 + 毫秒时间戳 + 4 位随机数
        String orderId = "MO" + System.currentTimeMillis() + String.format("%04d", new Random().nextInt(10000));
        // 收货地址做 JSON 快照，用户后续修改地址不影响已下单订单
        Map<String, Object> addressSnapshot = new HashMap<>();
        addressSnapshot.put("receiver", address.getReceiver());
        addressSnapshot.put("phone", address.getPhone());
        addressSnapshot.put("region", address.getRegion());
        addressSnapshot.put("detail", address.getDetail());

        // 初始化状态流转时间线，首节点为订单创建（created）
        List<Map<String, Object>> timeline = new ArrayList<>();
        Map<String, Object> entry = new HashMap<>();
        entry.put("status", ORDER_CREATED);
        entry.put("time", LocalDateTime.now().toString());
        timeline.add(entry);

        MallOrder order = new MallOrder();
        order.setOrderId(orderId);
        order.setUserId(userId);
        order.setStatus(ORDER_CREATED);
        order.setPointsCost(totalPoints);
        order.setPointsBalanceAfter(wallet.getPointsBalance());
        order.setAddressSnapshot(JSON.toJSONString(addressSnapshot));
        order.setStatusTimeline(JSON.toJSONString(timeline));
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        orderMapper.insert(order);

        // 写入订单明细并逐条扣减商品库存
        for (MallOrderItem item : items) {
            item.setOrderId(orderId);
            orderItemMapper.insert(item);

            MallProduct product = productMapper.selectOne(
                    new LambdaQueryWrapper<MallProduct>()
                            .eq(MallProduct::getProductId, item.getProductId()));
            product.setStock(product.getStock() - item.getQuantity());
            product.setUpdatedAt(LocalDateTime.now());
            productMapper.updateById(product);
        }

        return order;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅查询当前用户本人的订单（含全部状态），按创建时间倒序排列。</p>
     *
     * @param userId 当前用户
     * @return 当前用户订单列表
     */
    @Override
    public List<MallOrder> getOrders(String userId) {
        return orderMapper.selectList(
                new LambdaQueryWrapper<MallOrder>()
                        .eq(MallOrder::getUserId, userId)
                        .orderByDesc(MallOrder::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：按业务订单号与归属用户联合查询，防止越权查看他人订单；不存在或不属于本人时统一抛出订单不存在异常。</p>
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     * @return 订单实体
     * @throws BizException 订单不存在或不属于当前用户时抛出（ORDER_NOT_FOUND）
     */
    @Override
    public MallOrder getOrderById(String userId, String orderId) {
        MallOrder order = orderMapper.selectOne(
                new LambdaQueryWrapper<MallOrder>()
                        .eq(MallOrder::getOrderId, orderId)
                        .eq(MallOrder::getUserId, userId));
        if (order == null) {
            throw new BizException(ORDER_NOT_FOUND);
        }
        return order;
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验订单归属当前用户，再按业务订单号物理删除订单主表及对应明细；当前实现未限制可删状态、不自动退还积分，且方法未声明事务。</p>
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     * @throws BizException 订单不存在或不属于当前用户时抛出（ORDER_NOT_FOUND）
     */
    @Override
    public void deleteOrder(String userId, String orderId) {
        MallOrder order = getOrderById(userId, orderId);
        orderMapper.delete(
                new LambdaQueryWrapper<MallOrder>()
                        .eq(MallOrder::getOrderId, orderId));
        // 同步删除关联的订单明细行
        orderItemMapper.delete(
                new LambdaQueryWrapper<MallOrderItem>()
                        .eq(MallOrderItem::getOrderId, orderId));
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验订单归属当前用户，状态按 {@code created} → {@code paid} → {@code packing} → {@code shipping} → {@code delivered} 顺序推进一级；
     * 已在终态或未识别状态时抛 BizException；推进成功时在状态时间线 JSON 追加节点并更新订单，事务内提交。</p>
     *
     * @param userId  当前用户
     * @param orderId 订单 id
     * @throws BizException 订单不存在、不属于当前用户或订单已完成无法继续推进时抛出
     */
    @Override
    @Transactional
    public void advanceOrder(String userId, String orderId) {
        MallOrder order = getOrderById(userId, orderId);
        // 计算下一流转状态；已送达（delivered）为终态，返回 null 时拒绝继续推进
        String nextStatus = getNextStatus(order.getStatus());
        if (nextStatus == null) {
            throw new BizException(ORDER_ALREADY_FINISHED);
        }

        // 解析既有状态时间线并追加本次状态变更记录
        List<Map<String, Object>> timeline = JSON.parseObject(order.getStatusTimeline(), List.class);
        Map<String, Object> entry = new HashMap<>();
        entry.put("status", nextStatus);
        entry.put("time", LocalDateTime.now().toString());
        timeline.add(entry);

        order.setStatus(nextStatus);
        order.setStatusTimeline(JSON.toJSONString(timeline));
        order.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(order);
    }

    /**
     * 计算订单流转的下一状态。
     *
     * @param current 当前订单状态
     * @return 下一状态编码（created→paid→packing→shipping→delivered），已到终态或未识别状态时返回 null
     */
    private String getNextStatus(String current) {
        return switch (current) {
            case ORDER_CREATED -> ORDER_PAID;
            case ORDER_PAID -> ORDER_PACKING;
            case ORDER_PACKING -> ORDER_SHIPPING;
            case ORDER_SHIPPING -> ORDER_DELIVERED;
            default -> null;
        };
    }
}
