package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * App 端账号密码登录请求。
 * <p>{@code @NotBlank} 校验失败返回业务码 2001；账号不存在或密码错误返回业务失败。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class AppPasswordLoginRequest {

    /** 登录账号（{@code @NotBlank} 必填）；服务端会 trim 并转小写后再查询 */
    @NotBlank(message = ExceptionMessageConstants.ACCOUNT_NOT_BLANK)
    private String account;

    /** 登录密码明文（{@code @NotBlank} 必填），仅在传输层使用，服务端用 PBKDF2 校验后即丢弃 */
    @NotBlank(message = ExceptionMessageConstants.PASSWORD_NOT_BLANK)
    private String password;
}
