package com.mediwise.service;

import com.mediwise.entity.MallProduct;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品维护服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminProductService {

    /**
     * 查询全部商品（含下架）。
     *
     * @return 商品列表
     */
    List<MallProduct> list();

    /**
     * 新增或按 productId 更新商品字段。
     *
     * @param body 商品 JSON 字段映射
     */
    void save(Map<String, Object> body);

    /**
     * 按业务 productId 删除商品。
     *
     * @param productId 商品业务主键
     */
    void delete(String productId);
}