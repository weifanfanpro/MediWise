package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MallProduct;
import com.mediwise.service.AdminProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品 HTTP 入口。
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

    /** 商品封面直传 MinIO，返回 url */
    @PostMapping("/upload")
    public R<Map<String, String>> upload(@RequestParam("file") MultipartFile file) {
        String url = adminProductService.uploadCover(file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }

    @DeleteMapping("/{productId}")
    public R<Void> delete(@PathVariable String productId) {
        adminProductService.delete(productId);
        return R.ok();
    }
}
