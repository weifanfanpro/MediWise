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
 * <p>统一前缀 {@code /api/admin/products}，负责商品维护、封面上传与删除。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@RestController
@RequestMapping("/api/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

    /** 管理端积分商城商品维护服务 */
    private final AdminProductService adminProductService;

    /**
     * 查询全部商城商品（含上下架各状态）。
     *
     * @return 商品列表
     */
    @GetMapping
    public R<List<MallProduct>> list() {
        return R.ok(adminProductService.list());
    }

    /**
     * 新增或更新积分商城商品。
     *
     * @param body 请求体：商品字段键值对（如 {@code productId}、{@code name}、{@code pointsPrice}、{@code stock}、{@code status} 等，其中商品名称必填）
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 商品名称为空等参数校验不通过时抛出
     */
    @PostMapping
    public R<Void> save(@RequestBody Map<String, Object> body) {
        adminProductService.save(body);
        return R.ok();
    }

    /**
     * 商品封面直传 MinIO，返回 url。
     *
     * @param file 表单文件参数 {@code file}：封面图片
     * @return {@code data} 含 {@code url}（封面访问地址）
     * @throws com.mediwise.common.exception.BizException 未选择图片或文件类型不是图片时抛出
     */
    @PostMapping("/upload")
    public R<Map<String, String>> upload(@RequestParam("file") MultipartFile file) {
        String url = adminProductService.uploadCover(file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }

    /**
     * 按业务商品 ID 删除商品。
     *
     * @param productId 路径参数：商品业务标识 {@code product_id}
     * @return 空成功响应
     */
    @DeleteMapping("/{productId}")
    public R<Void> delete(@PathVariable String productId) {
        adminProductService.delete(productId);
        return R.ok();
    }
}
