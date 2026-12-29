package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端操作审计日志，对应表 {@code admin_operation_logs}；对应 Mapper 已预留，当前业务尚未统一写入。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("admin_operation_logs")
public class AdminOperationLog {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人登录名；系统操作或未采集到时可为 null */
    private String username;

    /** 操作类型/动作标识；未采集到时可为 null */
    private String action;

    /** 被操作业务对象的类型标识；非对象级操作或未知时可为 null */
    private String targetType;

    /** 被操作业务对象的标识（统一字符串存储，可兼容数值或业务单号）；无具体对象时可为 null */
    private String targetId;

    /** 操作详情文本或 JSON 字符串；无补充说明时可为 null */
    private String detail;

    /** 操作来源 IP 地址（IPv4 或 IPv6）；未采集到时可为 null */
    private String ip;

    /** 操作发生时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；历史或手工数据可为 null */
    private LocalDateTime createdAt;
}
