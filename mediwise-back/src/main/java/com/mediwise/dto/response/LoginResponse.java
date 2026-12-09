package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 登录/注册成功响应。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
@Builder
public class LoginResponse {

    /** JWT，客户端需以 {@code Authorization: Bearer <token>} 携带 */
    private String token;

    /** token 有效期（秒） */
    private Long expiresIn;

    /** 登录用户的基本资料 */
    private UserInfo user;

    /**
     * 登录用户的基本资料，只暴露前端渲染所需字段。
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

        /** 登录账号（不含 app_ 前缀） */
        private String account;
    }
}
