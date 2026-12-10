package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.entity.MallProduct;
import com.mediwise.mapper.MallProductMapper;
import com.mediwise.service.AdminProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品维护服务实现。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AdminProductServiceImpl implements AdminProductService {

    private final MallProductMapper productMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<MallProduct> list() {
        return productMapper.selectList(null);
    }

    /**
     * {@inheritDoc}
     * <p>实现：有 productId 且能查到则更新；否则插入新商品，默认 status=on。</p>
     */
    @Override
    public void save(Map<String, Object> body) {
        String productId = (String) body.get("productId");
        MallProduct product;
        if (productId != null) {
            product = productMapper.selectOne(
                    new LambdaQueryWrapper<MallProduct>()
                            .eq(MallProduct::getProductId, productId));
            if (product != null) {
                product.setName((String) body.get("name"));
                product.setDescription((String) body.get("description"));
                product.setCoverUrl((String) body.get("coverUrl"));
                product.setPointsPrice((Integer) body.get("pointsPrice"));
                product.setStock((Integer) body.get("stock"));
                product.setCategory((String) body.get("category"));
                product.setStatus((String) body.get("status"));
                product.setUpdatedAt(LocalDateTime.now());
                productMapper.updateById(product);
                return;
            }
        }

        product = new MallProduct();
        product.setProductId("p" + System.currentTimeMillis());
        product.setName((String) body.get("name"));
        product.setDescription((String) body.get("description"));
        product.setCoverUrl((String) body.get("coverUrl"));
        product.setPointsPrice((Integer) body.get("pointsPrice"));
        product.setStock((Integer) body.get("stock"));
        product.setCategory((String) body.get("category"));
        product.setStatus("on");
        product.setCreatedAt(LocalDateTime.now());
        product.setUpdatedAt(LocalDateTime.now());
        productMapper.insert(product);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(String productId) {
        productMapper.delete(
                new LambdaQueryWrapper<MallProduct>()
                        .eq(MallProduct::getProductId, productId));
    }
}