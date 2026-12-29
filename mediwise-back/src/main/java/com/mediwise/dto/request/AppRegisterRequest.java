package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * App 端注册请求。
 * <p>账号规则：4-32 位，字母/数字/下划线；密码 6-32 位。
 * 这里的校验规则必须与 App 端 {@code LoginUiState} 的表单校验保持一致，
 * 否则会出现「前端放行、后端报错」的体验割裂。
 * Bean Validation 校验失败统一返回业务码 2001（参数错误），账号重复等业务失败返回业务码 3001。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class AppRegisterRequest {

    /** 登录账号，4-32 位字母、数字或下划线；必填（{@code @NotBlank} + {@code @Pattern}），注册后统一转小写并生成用户 ID {@code app_<账号>} */
    @NotBlank(message = ExceptionMessageConstants.ACCOUNT_NOT_BLANK)
    @Pattern(regexp = "^[a-zA-Z0-9_]{4,32}$", message = ExceptionMessageConstants.ACCOUNT_PATTERN_HINT)
    private String account;

    /** 登录密码明文，6-32 位（{@code @NotBlank} + {@code @Size}）；服务端以 PBKDF2-HMAC-SHA256 加盐哈希后存储 */
    @NotBlank(message = ExceptionMessageConstants.PASSWORD_NOT_BLANK)
    @Size(min = 6, max = 32, message = ExceptionMessageConstants.PASSWORD_SIZE_HINT)
    private String password;

    /** 昵称，选填（{@code @Size(max=64)}，最长 64 字符）；不填或传 null 时以账号名作为默认昵称 */
    @Size(max = 64, message = ExceptionMessageConstants.NICKNAME_TOO_LONG)
    private String nickName;
}
