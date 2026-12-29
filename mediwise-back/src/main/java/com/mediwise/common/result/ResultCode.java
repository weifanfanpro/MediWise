package com.mediwise.common.result;

import lombok.Getter;

/**
 * 业务结果码。
 * <p>约定：0 为成功；1xxx 为会话类错误；2xxx 为参数类错误；3xxx 为业务规则错误；500 为系统错误。
 * 鉴权失败时 {@link com.mediwise.interceptor.JwtInterceptor} 会据此返回
 * {@link #UNAUTHORIZED} 或 {@link #TOKEN_EXPIRED}，客户端的网络层需能识别这两个码。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Getter
public enum ResultCode {

    /** 成功 */
    SUCCESS(0, "ok"),

    /** 未登录：缺少 token、token 被篡改，或在其它设备重新登录导致旧 token 失效 */
    UNAUTHORIZED(1001, "未登录"),

    /** token 已过期：签名有效但超过有效期，客户端应引导重新登录 */
    TOKEN_EXPIRED(1002, "登录已过期，请重新登录"),

    /** 参数校验失败，由 {@code @Valid} 触发 */
    PARAM_ERROR(2001, "参数错误"),

    /** 业务规则不满足，如账号重复注册、账号或密码错误 */
    BIZ_ERROR(3001, "业务异常"),

    /** 未预期的系统异常，不回显细节 */
    SYSTEM_ERROR(500, "系统繁忙，请稍后再试");

    /** 业务码，写入响应体的 code 字段 */
    private final int code;

    /** 默认提示文案 */
    private final String message;

    /**
     * 构造业务结果码枚举项。
     *
     * @param code    业务码（写入响应体 {@code code} 字段）
     * @param message 默认提示文案
     */
    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
