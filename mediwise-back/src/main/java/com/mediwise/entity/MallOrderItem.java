package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 订单明细行，对应表 {@code mall_order_items}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("mall_order_items")
public class MallOrderItem {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联订单号 */
    private String orderId;

    /** 商品 id */
    private String productId;

    /** 商品名称快照 */
    private String productName;

    /** 封面快照 */
    private String coverUrl;

    /** 成交积分单价 */
    private Integer pointsPrice;

    /** 数量 */
    private Integer quantity;
}