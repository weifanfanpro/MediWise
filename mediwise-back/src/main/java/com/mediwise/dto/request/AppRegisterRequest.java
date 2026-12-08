package com.mediwise.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * App 端注册请求。
 * <p>账号规则：4-32 位，字母/数字/下划线；密码 6-32 位。
 * 这里的校验规则必须与 App 端 {@code LoginUiState} 的表单校验保持一致，
 * 否则会出现「前端放行、后端报错」的体验割裂。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class AppRegisterRequest {

    /** 登录账号，4-32 位字母、数字或下划线 */
    @NotBlank(message = "账号不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_]{4,32}$", message = "账号需为 4-32 位字母、数字或下划线")
    private String account;

    /** 登录密码明文，6-32 位 */
    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需为 6-32 位")
    private String password;

    /** 昵称，选填；不填时以账号名作为默认昵称 */
    @Size(max = 64, message = "昵称过长")
    private String nickName;
}
