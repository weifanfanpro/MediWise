package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端登录会话，对应表 {@code admin_sessions}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("admin_sessions")
public class AdminSession {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 管理员用户名 */
    private String username;

    /** 会话 token */
    private String token;

    /** 登录 IP */
    private String ip;

    /** 过期时间戳（毫秒） */
    private Long expiresAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}