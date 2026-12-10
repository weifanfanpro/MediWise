package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * App 用户资料出参：覆盖登录资料与 {@code /auth/me}、资料页所需字段，不包含密码哈希。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class UserProfileResponse {

    /** 用户主键：{@code app_<账号>} */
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

    /** 性别：0 未知 1 男 2 女 */
    private Integer gender;

    /** 账号状态：active / disabled */
    private String status;

    /** 会员等级 */
    private String memberLevel;

    /** 注册时间 */
    private LocalDateTime createdAt;

    /** 资料更新时间 */
    private LocalDateTime updatedAt;

    /** 最近登录时间 */
    private LocalDateTime lastLoginAt;
}