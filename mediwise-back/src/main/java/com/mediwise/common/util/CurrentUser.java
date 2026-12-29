package com.mediwise.common.util;

import com.mediwise.interceptor.JwtInterceptor;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 从当前 HTTP 请求取得 App 登录用户主键（依赖 {@link JwtInterceptor} 鉴权后写入的请求属性）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public final class CurrentUser {

    /** 工具类禁止实例化。 */
    private CurrentUser() {
    }

    /**
     * 返回鉴权通过后写入请求域的用户主键。
     *
     * @param request 当前请求
     * @return 用户主键，未鉴权时为 null
     */
    public static String id(HttpServletRequest request) {
        return (String) request.getAttribute(JwtInterceptor.ATTR_USER_ID);
    }
}