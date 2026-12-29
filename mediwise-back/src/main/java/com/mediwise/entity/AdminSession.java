package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端登录会话，对应表 {@code admin_sessions}。
 * <p>会话同时写入 Redis {@code admin:session:}，当前登录态校验以 Redis 为准，本表用于持久化留痕。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("admin_sessions")
public class AdminSession {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 管理员登录名，对应 {@link AdminAccount} 的 {@code getUsername()} 字段值 */
    private String username;

    /** 会话 token（去连字符的 32 位 UUID 字符串），全局唯一；请求鉴权支持 Bearer 前缀 */
    private String token;

    /** 登录来源 IP；当前登录实现未写入该列，通常为数据库默认空串或 null */
    private String ip;

    /** 会话过期时间戳，单位为 Unix 毫秒；登录时按创建时间加 8 小时生成，可为 null */
    private Long expiresAt;

    /** 会话创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 记录最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；登录写入时初始化 */
    private LocalDateTime updatedAt;
}
