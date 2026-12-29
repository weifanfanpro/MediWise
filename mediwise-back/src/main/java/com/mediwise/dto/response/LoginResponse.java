package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 登录/注册成功响应。
 * <p>由统一响应 {@code R} 包装（{@code code=0} 表示成功）；token 同时写入服务端 Redis 会话。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@Builder
public class LoginResponse {

    /** JWT 字符串（不含 {@code Bearer } 前缀），客户端需以 {@code Authorization: Bearer <token>} 请求头携带 */
    private String token;

    /** token 有效期（单位：秒），与 JWT 过期时间及 Redis 会话 TTL 一致 */
    private Long expiresIn;

    /** 登录/注册用户的基本资料 */
    private UserInfo user;

    /**
     * 登录用户的基本资料，只暴露前端渲染所需字段（不含密码哈希、账号状态与积分信息）。
     *
     * @author mediwise
     * @date 2026/12/08
     */
    @Data
    @Builder
    public static class UserInfo {

        /** 用户主键：{@code app_<账号>} */
        private String id;

        /** 昵称 */
        private String nickName;

        /** 头像地址，可能为空串 */
        private String avatarUrl;

        /** 性别：0 未知 1 男 2 女 */
        private Integer gender;

        /** 手机号，可为空 */
        private String phone;

        /** 邮箱，可为空 */
        private String email;

        /** 登录账号（不含 {@code app_} 前缀，已转小写） */
        private String account;
    }
}
