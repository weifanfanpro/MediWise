package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分商城订单，对应表 {@code mall_orders}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("mall_orders")
public class MallOrder {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务订单号 */
    private String orderId;

    /** 下单用户 */
    private String userId;

    /** 订单状态 */
    private String status;

    /** 消耗积分 */
    private Integer pointsCost;

    /** 扣减后余额快照 */
    private Integer pointsBalanceAfter;

    /** 收货地址快照 JSON */
    private String addressSnapshot;

    /** 状态时间线 JSON */
    private String statusTimeline;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}