package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * App 用户实体，对应表 {@code users}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("users")
public class User {

    /** 用户主键，格式 {@code app_<账号>}（IdType.INPUT，由注册业务生成，非自增） */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 用户昵称；注册未填写时以账号名等默认值兜底，数据库层允许 null */
    private String nickName;

    /** 头像 URL；未设置时为空串 */
    private String avatarUrl;

    /** App 端登录账号（注册/登录前统一去首尾空白并转小写），唯一索引 uk_users_account */
    private String account;

    /** PBKDF2-HMAC-SHA256 加盐密码哈希，格式 pbkdf2$迭代次数$盐(Base64)$哈希(Base64)；仅服务端校验，接口出参必须排除 */
    private String passwordHash;

    /** 手机号（未用于账号密码登录）；未填写时通常为空串，可有普通索引 */
    private String phone;

    /** 邮箱地址；未填写时通常为空串 */
    private String email;

    /** 性别：0 未知、1 男、2 女，默认 0 */
    private Integer gender;

    /** 账号状态：active 正常 / disabled 禁用（禁止登录但保留数据），默认 active */
    private String status;

    /** 会员等级文本，数据库默认“普通会员”；当前未在代码中做强字典约束或等级权益计算 */
    private String memberLevel;

    /** 注册/创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 资料或登录状态最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;

    /** 最近登录成功时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；每次登录成功刷新，未登录过时可为 null */
    private LocalDateTime lastLoginAt;
}
