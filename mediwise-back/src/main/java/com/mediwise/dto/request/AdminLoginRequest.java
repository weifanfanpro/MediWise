package com.mediwise.dto.request;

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
    @NotBlank(message = "用户名不能为空")
    private String username;
    @NotBlank(message = "密码不能为空")
    private String password;
}
