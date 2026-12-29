package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理后台账号密码登录请求。
 * <p>账号密码校验失败返回业务失败，字段校验失败返回业务码 2001（参数错误）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AdminLoginRequest {
    /** 管理员登录名（对应 admin_accounts.username）；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.USERNAME_NOT_BLANK)
    private String username;

    /** 登录密码明文（仅传输层使用，服务端校验密码哈希后即丢弃）；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.PASSWORD_NOT_BLANK)
    private String password;
}
