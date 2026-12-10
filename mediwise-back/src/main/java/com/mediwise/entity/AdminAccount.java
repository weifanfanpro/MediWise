package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理后台账号，对应表 {@code admin_accounts}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("admin_accounts")
public class AdminAccount {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录名 */
    private String username;

    /** 显示名称 */
    private String displayName;

    /** 密码哈希（仅服务端使用，不得出现在 API 出参） */
    private String passwordHash;

    /** 邮箱 */
    private String email;

    /** 手机 */
    private String phone;

    /** 角色 */
    private String role;

    /** 权限 JSON */
    private String permissions;

    /** 账号状态 */
    private String status;

    /** 创建人 */
    private String createdBy;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 最近登录时间 */
    private LocalDateTime lastLoginAt;
}