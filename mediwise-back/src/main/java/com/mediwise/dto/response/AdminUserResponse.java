package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端用户列表出参，字段与 {@link com.mediwise.entity.User} 一致但不含 {@code passwordHash}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AdminUserResponse {

    /** 用户主键 */
    private String id;

    /** 昵称 */
    private String nickName;

    /** 头像地址 */
    private String avatarUrl;

    /** 登录账号 */
    private String account;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 性别 */
    private Integer gender;

    /** 账号状态 */
    private String status;

    /** 会员等级 */
    private String memberLevel;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 最近登录时间 */
    private LocalDateTime lastLoginAt;
}