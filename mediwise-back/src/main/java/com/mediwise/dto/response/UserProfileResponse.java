package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * App 用户资料出参：覆盖登录资料与 {@code /auth/me}、资料页所需字段，不包含密码哈希。
 * <p>时间字段序列化为 ISO 日期时间字符串（如 {@code 2026-12-29T08:00:00}）。</p>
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

    /** 头像地址，可能为空串或 null */
    private String avatarUrl;

    /** 登录账号（不含 {@code app_} 前缀，已转小写） */
    private String account;

    /** 手机号，未绑定时可为空串或 null */
    private String phone;

    /** 邮箱，未绑定时可为空串或 null */
    private String email;

    /** 性别：0 未知 1 男 2 女 */
    private Integer gender;

    /** 账号状态：{@code active} 正常 / {@code disabled} 禁用（禁用后禁止登录） */
    private String status;

    /** 会员等级名称（如「普通会员」） */
    private String memberLevel;

    /** 注册时间 */
    private LocalDateTime createdAt;

    /** 资料最后更新时间 */
    private LocalDateTime updatedAt;

    /** 最近登录时间；从未登录成功过时为 null */
    private LocalDateTime lastLoginAt;
}