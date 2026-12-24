package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理后台账号密码登录。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AdminLoginRequest {
    @NotBlank(message = ExceptionMessageConstants.USERNAME_NOT_BLANK)
    private String username;
    @NotBlank(message = ExceptionMessageConstants.PASSWORD_NOT_BLANK)
    private String password;
}
