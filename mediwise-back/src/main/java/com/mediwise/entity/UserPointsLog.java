package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分变动流水，对应表 {@code user_points_logs}；与钱包余额变更在同一事务内写入。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_points_logs")
public class UserPointsLog {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 积分归属用户 id（关联 users.id） */
    private String userId;

    /** 流水类型：earn 收入（加分）/ spend 支出（减分）；由加减分方法固定写入 */
    private String type;

    /** 积分变动值（带正负号）：加分为正数、减分为负数，与 type 一致 */
    private Integer delta;

    /** 业务来源标识，如 takeMedicine 服药打卡、mallOrder 商城下单、admin_adjust 后台人工调整 */
    private String source;

    /** 关联业务标识或附言：takeMedicine 存提醒 id，admin_adjust 按现有约定存调整原因，mallOrder 当前传空串；可为 null/空串 */
    private String refId;

    /** 原因说明列（表注释示例 takeMedicine、newUser）；当前 PointsServiceImpl 写入时未赋值，通常为 null */
    private String reason;

    /** 变动发生时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），列表按该字段倒序 */
    private LocalDateTime createdAt;
}
