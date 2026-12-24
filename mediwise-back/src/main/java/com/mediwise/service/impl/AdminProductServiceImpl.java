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

@Service
@RequiredArgsConstructor
public class AdminProductServiceImpl implements AdminProductService {

    private final MallProductMapper productMapper;
    private final MinioUtil minioUtil;

    @Override
    public List<MallProduct> list() {
        return productMapper.selectList(null);
    }

    @Override
    public void save(Map<String, Object> body) {
        String name = str(body.get("name"));
        if (!StringUtils.hasText(name)) {
            throw new BizException(PRODUCT_NAME_REQUIRED);
        }
        String productId = str(body.get("productId"));
        MallProduct product;
        if (StringUtils.hasText(productId)) {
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

    @Override
    public void delete(String productId) {
        productMapper.delete(
                new LambdaQueryWrapper<MallProduct>()
                        .eq(MallProduct::getProductId, productId));
    }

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

    private static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw).trim();
    }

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
