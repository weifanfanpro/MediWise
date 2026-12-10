package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分变动流水，对应表 {@code user_points_logs}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_points_logs")
public class UserPointsLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户 id */
    private String userId;

    /** 流水类型 */
    private String type;

    /** 变动分值（正负） */
    private Integer delta;

    /** 业务来源 */
    private String source;

    /** 关联业务 id */
    private String refId;

    /** 展示原因 */
    private String reason;

    /** 创建时间 */
    private LocalDateTime createdAt;
}