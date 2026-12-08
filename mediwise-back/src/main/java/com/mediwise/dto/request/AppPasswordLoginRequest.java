package com.mediwise.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * App 端账号密码登录请求。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class AppPasswordLoginRequest {

    /** 登录账号，服务端会 trim 并转小写后再查询 */
    @NotBlank(message = "账号不能为空")
    private String account;

    /** 登录密码明文，仅在传输层使用，服务端用 PBKDF2 校验后即丢弃 */
    @NotBlank(message = "密码不能为空")
    private String password;
}
