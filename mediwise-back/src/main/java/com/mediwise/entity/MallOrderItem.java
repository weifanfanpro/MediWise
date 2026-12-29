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

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属业务订单号，对应 {@link MallOrder} 的业务订单号（非订单自增主键） */
    private String orderId;

    /** 业务商品 id，对应 {@link MallProduct} 的业务商品 id（非商品自增主键） */
    private String productId;

    /** 下单时商品名称快照；商品改名后不回溯更新，可为 null */
    private String productName;

    /** 下单时商品封面 URL 快照；无封面时为空串或 null */
    private String coverUrl;

    /** 成交时积分单价（单位：积分），商品后续调价不影响本明细 */
    private Integer pointsPrice;

    /** 购买数量，默认 1；行积分小计为 pointsPrice × quantity（小计不落库） */
    private Integer quantity;
}
