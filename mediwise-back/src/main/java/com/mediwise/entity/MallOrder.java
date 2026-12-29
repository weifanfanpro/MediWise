package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分商城订单，对应表 {@code mall_orders}。
 * <p>下单时同步扣减积分并扣减商品库存；订单状态按固定流程单向推进至已签收。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("mall_orders")
public class MallOrder {

    /** 自增主键（内部数据库 id） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务订单号，全局唯一（格式如 MO 加时间戳与随机后缀），订单明细通过该值关联 */
    private String orderId;

    /** 下单用户 id，对应 {@link User} 的用户主键 */
    private String userId;

    /** 订单状态：created 已创建 / paid 已支付 / packing 备货中 / shipping 配送中 / delivered 已签收；创建后依次流转 */
    private String status;

    /** 本单消耗的总积分数（各明细积分单价 × 数量之和） */
    private Integer pointsCost;

    /** 下单扣减积分后的账户余额快照；下单流程会写入，历史数据可为 null */
    private Integer pointsBalanceAfter;

    /**
     * 下单时的收货地址快照 JSON 字符串，包含 receiver、phone、region、detail；
     * 地址后续修改不影响本快照，未保存时为 null
     */
    private String addressSnapshot;

    /**
     * 订单状态时间线 JSON 数组字符串，每项含 status 与 time；
     * time 为 {@link LocalDateTime#toString()} 生成的 ISO-8601 本地日期时间（如 yyyy-MM-ddTHH:mm:ss，可带小数秒）
     */
    private String statusTimeline;

    /** 下单时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近状态变更时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
