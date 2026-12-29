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
 * @date 2026/12/29
 */
@Data
@TableName("mall_products")
public class MallProduct {

    /** 自增主键（内部数据库 id） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务商品 id，全局唯一（后台新建格式如 p 加时间戳），对外查询与订单关联使用该值 */
    private String productId;

    /** 商品名称 */
    private String name;

    /** 商品详情描述；未填写或数据库 TEXT 无值时可为 null */
    private String description;

    /** 商品封面图 URL（MinIO 等地址）；无封面时为空串 */
    private String coverUrl;

    /** 积分售价（单位：积分），默认 0；兑换下单按该价格扣减积分 */
    private Integer pointsPrice;

    /** 现金参考售价（单位：元，保留两位小数），默认 0.00；当前积分兑换流程不使用该字段计价 */
    private BigDecimal cashPrice;

    /** 当前可售库存数量，默认 0；下单前校验库存并在事务内扣减 */
    private Integer stock;

    /** 上架状态：on 上架（App 可见、可兑换）/ off 下架（App 列表与下单过滤），默认 on */
    private String status;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
