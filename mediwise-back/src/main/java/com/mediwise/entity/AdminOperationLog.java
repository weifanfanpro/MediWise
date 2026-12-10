package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端操作审计日志，对应表 {@code admin_operation_logs}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("admin_operation_logs")
public class AdminOperationLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人用户名 */
    private String username;

    /** 动作标识 */
    private String action;

    /** 目标类型 */
    private String targetType;

    /** 目标 id */
    private String targetId;

    /** 详情 JSON / 文本 */
    private String detail;

    /** 操作 IP */
    private String ip;

    /** 操作时间 */
    private LocalDateTime createdAt;
}