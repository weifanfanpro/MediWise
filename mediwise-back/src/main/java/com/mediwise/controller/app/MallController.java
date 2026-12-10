package com.mediwise.controller.app;

/**
 * App 积分商城，前缀 {@code /api/app/mall}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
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

@RestController
@RequestMapping("/api/app/mall")
@RequiredArgsConstructor
public class MallController {

    private final MallService mallService;

    @GetMapping("/products")
    public R<List<MallProduct>> products() {
        return R.ok(mallService.getProducts());
    }

    @GetMapping("/products/{productId}")
    public R<MallProduct> productById(@PathVariable String productId) {
        return R.ok(mallService.getProductById(productId));
    }

    @PostMapping("/orders")
    public R<MallOrder> createOrder(HttpServletRequest request,
                                     @Valid @RequestBody CreateOrderRequest orderRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.createOrder(userId, orderRequest));
    }

    @GetMapping("/orders")
    public R<List<MallOrder>> orders(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.getOrders(userId));
    }

    @GetMapping("/orders/{orderId}")
    public R<MallOrder> orderById(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        return R.ok(mallService.getOrderById(userId, orderId));
    }

    @DeleteMapping("/orders/{orderId}")
    public R<Void> deleteOrder(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        mallService.deleteOrder(userId, orderId);
        return R.ok();
    }

    @PostMapping("/orders/{orderId}/advance")
    public R<Void> advanceOrder(HttpServletRequest request, @PathVariable String orderId) {
        String userId = CurrentUser.id(request);
        mallService.advanceOrder(userId, orderId);
        return R.ok();
    }
}