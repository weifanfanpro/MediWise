package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 积分商城商品，对应表 {@code mall_products}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("mall_products")
public class MallProduct {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务商品 id */
    private String productId;

    /** 商品名称 */
    private String name;

    /** 描述 */
    private String description;

    /** 封面图 */
    private String coverUrl;

    /** 积分单价 */
    private Integer pointsPrice;

    /** 现金价（可选） */
    private BigDecimal cashPrice;

    /** 原价展示 */
    private BigDecimal originalPrice;

    /** 库存 */
    private Integer stock;

    /** 销量 */
    private Integer salesCount;

    /** 评分 */
    private BigDecimal rating;

    /** 分类 */
    private String category;

    /** 上架状态 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}