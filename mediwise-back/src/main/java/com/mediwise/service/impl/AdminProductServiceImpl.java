package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.entity.MallProduct;
import com.mediwise.mapper.MallProductMapper;
import com.mediwise.service.AdminProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端积分商城商品维护服务实现，提供商品查询、新增更新、删除与封面上传能力。
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Service
@RequiredArgsConstructor
public class AdminProductServiceImpl implements AdminProductService {

    /** 商城商品 Mapper。 */
    private final MallProductMapper productMapper;

    /** MinIO 工具类，用于上传商品封面图片到商城桶。 */
    private final MinioUtil minioUtil;

    /**
     * 查询全部商城商品列表。
     *
     * @return 全部商品列表，不做筛选与显式排序
     */
    @Override
    public List<MallProduct> list() {
        return productMapper.selectList(null);
    }

    /**
     * 新增或更新商城商品。
     *
     * @param body 商品参数，包含 name（必填）、productId（可选，命中已有商品则更新）、description、coverUrl、pointsPrice（默认 0）、stock（默认 0）、status（on/off）
     * @throws BizException 商品名称 name 为空或纯空白时抛出
     */
    @Override
    public void save(Map<String, Object> body) {
        String name = str(body.get("name"));
        if (!StringUtils.hasText(name)) {
            throw new BizException(PRODUCT_NAME_REQUIRED);
        }
        String productId = str(body.get("productId"));
        MallProduct product;
        if (StringUtils.hasText(productId)) {
            // 传入 productId 且命中已有商品时执行更新并返回
            product = productMapper.selectOne(
                    new LambdaQueryWrapper<MallProduct>()
                            .eq(MallProduct::getProductId, productId));
            if (product != null) {
                applyFields(product, body);
                product.setUpdatedAt(LocalDateTime.now());
                productMapper.updateById(product);
                return;
            }
        }

        // 新建分支：商品 ID 统一按 "p" + 时间戳 重新生成，status 为空时默认上架 on
        product = new MallProduct();
        product.setProductId("p" + System.currentTimeMillis());
        applyFields(product, body);
        if (!StringUtils.hasText(product.getStatus())) {
            product.setStatus("on");
        }
        product.setCreatedAt(LocalDateTime.now());
        product.setUpdatedAt(LocalDateTime.now());
        productMapper.insert(product);
    }

    /**
     * 按业务商品 ID 删除商城商品。
     *
     * @param productId 业务商品 ID（product_id），不存在时静默忽略
     */
    @Override
    public void delete(String productId) {
        productMapper.delete(
                new LambdaQueryWrapper<MallProduct>()
                        .eq(MallProduct::getProductId, productId));
    }

    /**
     * 上传商品封面到 MinIO，返回可访问 URL。
     * <p>实现：上传至商城桶 products/temp 目录下（尚未关联具体商品 ID），后续保存商品时将返回的 URL 写入 coverUrl。</p>
     *
     * @param file 封面图片文件，不能为空且 Content-Type 须以 image/ 开头
     * @return 图片的可访问 URL
     * @throws BizException 文件为空、类型非图片或 MinIO 上传失败时抛出
     */
    @Override
    public String uploadCover(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(IMAGE_SELECT_REQUIRED);
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BizException(IMAGE_TYPE_ONLY);
        }
        return minioUtil.uploadMallImage(file, "temp");
    }

    /**
     * 将请求体中的商品字段填充到商品实体。
     * <p>pointsPrice、stock 解析失败或缺省时回退为 0；status 仅在 on / off 时覆盖，其他值保持实体原状态。</p>
     *
     * @param product 目标商品实体
     * @param body    商品参数键值对
     */
    private void applyFields(MallProduct product, Map<String, Object> body) {
        product.setName(str(body.get("name")));
        product.setDescription(str(body.get("description")));
        product.setCoverUrl(str(body.get("coverUrl")));
        product.setPointsPrice(parseInt(body.get("pointsPrice"), 0));
        product.setStock(parseInt(body.get("stock"), 0));
        String status = str(body.get("status"));
        if ("on".equals(status) || "off".equals(status)) {
            product.setStatus(status);
        }
    }

    /**
     * 将任意对象转为去除首尾空白的字符串。
     *
     * @param raw 原始值，可为 null
     * @return 字符串结果；raw 为 null 时返回 null
     */
    private static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw).trim();
    }

    /**
     * 将原始值解析为整数，兼容数字与字符串输入。
     *
     * @param raw          原始值，可为 null
     * @param defaultValue 为空或非合法整数时的回退值
     * @return 解析出的整数值，失败时返回 defaultValue
     */
    private static Integer parseInt(Object raw, int defaultValue) {
        if (raw == null) return defaultValue;
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw));
        } catch (Exception e) {
            return defaultValue;
        }
    }
}
