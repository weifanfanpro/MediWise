package com.mediwise.common.exception;

import com.mediwise.common.result.ResultCode;
import lombok.Getter;

/**
 * 业务异常。
 * <p>由 {@link GlobalExceptionHandler} 统一转换为 {@code R.fail(code, message)}，
 * 业务代码只需抛出本异常，无需关心 HTTP 状态码。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Getter
public class BizException extends RuntimeException {

    /** 业务码，默认 {@link ResultCode#BIZ_ERROR} */
    private final int code;

    /**
     * 以默认业务码构造异常。
     *
     * @param message 面向用户的提示文案
     */
    public BizException(String message) {
        super(message);
        this.code = ResultCode.BIZ_ERROR.getCode();
    }

    /**
     * 指定业务码构造异常，用于需要精确表达错误类型（如未登录、参数错误）的场景。
     *
     * @param code    业务码
     * @param message 面向用户的提示文案
     */
    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 以结果码枚举构造异常，业务码与文案都取自枚举。
     *
     * @param resultCode 结果码枚举
     */
    public BizException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.code = resultCode.getCode();
    }
}
