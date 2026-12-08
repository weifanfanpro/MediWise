package com.mediwise.common.result;

import lombok.Data;

/**
 * 统一响应外壳：{@code {code, message, data}}。
 * <p>正常与业务异常都走这里，HTTP 状态码通常为 200；
 * 仅鉴权拦截器的「未携带凭证」场景会同时返回 HTTP 401。</p>
 *
 * @param <T> 业务数据类型
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class R<T> {

    /** 业务码，0 表示成功，其余见 {@link ResultCode} */
    private int code;

    /** 提示文案，成功时为 "ok" */
    private String message;

    /** 业务数据，失败时通常为 null */
    private T data;

    /**
     * 成功并携带数据。
     *
     * @param data 业务数据
     * @param <T>  业务数据类型
     * @return 成功响应
     */
    public static <T> R<T> ok(T data) {
        R<T> r = new R<>();
        r.setCode(ResultCode.SUCCESS.getCode());
        r.setMessage(ResultCode.SUCCESS.getMessage());
        r.setData(data);
        return r;
    }

    /**
     * 成功且无返回数据。
     *
     * @param <T> 业务数据类型
     * @return 成功响应
     */
    public static <T> R<T> ok() {
        return ok(null);
    }

    /**
     * 失败响应。
     *
     * @param code    业务码
     * @param message 提示文案
     * @param <T>     业务数据类型
     * @return 失败响应
     */
    public static <T> R<T> fail(int code, String message) {
        R<T> r = new R<>();
        r.setCode(code);
        r.setMessage(message);
        return r;
    }

    /**
     * 以结果码枚举构造失败响应。
     *
     * @param resultCode 结果码枚举
     * @param <T>        业务数据类型
     * @return 失败响应
     */
    public static <T> R<T> fail(ResultCode resultCode) {
        return fail(resultCode.getCode(), resultCode.getMessage());
    }
}
