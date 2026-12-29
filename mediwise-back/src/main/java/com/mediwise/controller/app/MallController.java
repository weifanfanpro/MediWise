package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.CreateOrderRequest;
import com.mediwise.entity.MallOrder;
import com.mediwise.entity.MallProduct;
import com.mediwise.service.MallService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * App 积分商城，前缀 {@code /api/app/mall}。
 * <p>需登录态。商品浏览仅返回上架商品；订单按用户隔离，扣积分、减库存与写订单在事务内完成。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/mall")
@RequiredArgsConstructor
public class MallController {

    /** 积分商城商品与订单服务 */
    private final MallService mallService;

    /**
     * 查询积分商城在售商品列表。
     *
     * @return 上架状态（{@code status=on}）的商品列表
     */
    @GetMapping("/products")
    public R<List<MallProduct>> products() {
        return R.ok(mallService.getProducts());
    }

    /**
     * 查询单个商品详情。
     *
     * @param productId 路径参数：商品业务 ID（{@code product_id}）
     * @return 商品详情
     * @throws com.mediwise.common.exception.BizException 商品不存在或已下架时抛出
     */
    @GetMapping("/products/{productId}")
    public R<MallProduct> productById(@PathVariable String productId) {
        return R.ok(mallService.getProductById(productId));
    }

    /**
     * 创建积分兑换订单（事务内校验地址归属、扣减积分与商品库存、生成 {@code created} 状态订单）。
     *
     * @param request     当前请求
     * @param orderRequest 请求体：收货地址 ID 与商品明细列表（商品 ID + 数量，经 {@code @Valid} 校验）
     * @return 创建成功的订单（含积分消耗、兑换后余额与状态时间线）
     * @throws com.mediwise.common.exception.BizException 地址不属于本人、商品已下架、库存不足或积分余额不足时抛出
     */
    @PostMapping("/orders")
    public R<MallOrder> createOrder(HttpServletRequest request,
                                     @Valid @RequestBody CreateOrderRequest orderRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.createOrder(userId, orderRequest));
    }

    /**
     * 查询当前用户的订单列表。
     *
     * @param request 当前请求
     * @return 当前用户的订单列表，按创建时间倒序
     */
    @GetMapping("/orders")
    public R<List<MallOrder>> orders(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.getOrders(userId));
    }

    /**
     * 查询订单详情（带归属校验，仅能查看本人订单）。
     *
     * @param request 当前请求
     * @param orderId 路径参数：业务订单号 {@code order_id}
     * @return 订单详情
     * @throws com.mediwise.common.exception.BizException 订单不存在或不属于当前用户时抛出
     */
    @GetMapping("/orders/{orderId}")
    public R<MallOrder> orderById(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.getOrderById(userId, orderId));
    }

    /**
     * 删除订单（连同订单明细一并删除，仅限本人订单；接口层未额外限制订单状态）。
     *
     * @param request 当前请求
     * @param orderId 路径参数：业务订单号 {@code order_id}
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 订单不存在或不属于当前用户时抛出
     */
    @DeleteMapping("/orders/{orderId}")
    public R<Void> deleteOrder(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        mallService.deleteOrder(userId, orderId);
        return R.ok();
    }

    /**
     * 推进本人订单到下一履约状态：{@code created → paid → packing → shipping → delivered}，并追加状态时间线。
     *
     * @param request 当前请求
     * @param orderId 路径参数：业务订单号 {@code order_id}
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 订单不存在、不属于本人或已是终态 {@code delivered} 时抛出
     */
    @PostMapping("/orders/{orderId}/advance")
    public R<Void> advanceOrder(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        mallService.advanceOrder(userId, orderId);
        return R.ok();
    }
}
