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

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 管理员登录名，全局唯一；默认超级管理员为 admin */
    private String username;

    /** 后台界面显示名称；未填写时为空串 */
    private String displayName;

    /** 密码的 SHA-256 十六进制哈希；仅服务端校验使用，不得出现在 API 出参中 */
    private String passwordHash;

    /** 联系邮箱；未填写时通常为空串 */
    private String email;

    /** 联系手机号；未填写时通常为空串 */
    private String phone;

    /** 角色：super_admin 超级管理员、operator 运营、cs 客服、tech 技术、finance 财务；默认 operator */
    private String role;

    /** 权限列表 JSON 字符串（预留扩展）；当前服务端鉴权主要按 role 校验，未读取该字段，可为 null */
    private String permissions;

    /** 账号状态：enabled 启用 / disabled 禁用；禁用后拒绝登录，默认 enabled */
    private String status;

    /** 创建人登录名；后台创建时记录操作者，初始化超级管理员或未填写时可为空串/null */
    private String createdBy;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;

    /** 最近登录成功时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；从未登录时为 null */
    private LocalDateTime lastLoginAt;
}
