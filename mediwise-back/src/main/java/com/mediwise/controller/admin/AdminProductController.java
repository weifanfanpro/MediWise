package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MallProduct;
import com.mediwise.service.AdminProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品 HTTP 入口。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

    private final AdminProductService adminProductService;

    @GetMapping
    public R<List<MallProduct>> list() {
        return R.ok(adminProductService.list());
    }

    @PostMapping
    public R<Void> save(@RequestBody Map<String, Object> body) {
        adminProductService.save(body);
        return R.ok();
    }

    @DeleteMapping("/{productId}")
    public R<Void> delete(@PathVariable String productId) {
        adminProductService.delete(productId);
        return R.ok();
    }
}