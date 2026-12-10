package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 积分商城商品，对应表 {@code mall_products}。
 */
@Data
@TableName("mall_products")
public class MallProduct {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String productId;

    private String name;

    private String description;

    private String coverUrl;

    private Integer pointsPrice;

    private BigDecimal cashPrice;

    private Integer stock;

    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
