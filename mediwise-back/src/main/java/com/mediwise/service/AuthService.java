package com.mediwise.service;

import com.mediwise.dto.request.AppPasswordLoginRequest;
import com.mediwise.dto.request.AppRegisterRequest;
import com.mediwise.dto.response.LoginResponse;

/**
 * 认证服务：App 账号密码登录。
 * <p>用户主键格式为 {@code app_<账号>}。
 * 登录成功后会把 token 写入 Redis（{@code auth:token:<用户主键>}），
 * 天然形成单点登录——同一账号再次登录会顶掉旧 token。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
public interface AuthService {

    /**
     * App 端注册：账号 + 密码，注册成功后直接签发 token（免去二次登录）。
     * <p>账号统一转小写存储并做唯一性校验，同时初始化新用户积分钱包。</p>
     *
     * @param request 注册请求，账号 4-32 位字母/数字/下划线，密码 6-32 位
     * @return 登录响应，包含 token、有效期与用户资料
     * @throws com.mediwise.common.exception.BizException 账号已存在时抛出
     */
    LoginResponse appRegister(AppRegisterRequest request);

    /**
     * App 端账号密码登录。
     * <p>账号不存在与密码错误返回同一句提示，避免被用来探测账号是否注册。</p>
     *
     * @param request 登录请求
     * @return 登录响应，包含 token、有效期与用户资料
     * @throws com.mediwise.common.exception.BizException 账号或密码错误、账号被禁用时抛出
     */
    LoginResponse appLogin(AppPasswordLoginRequest request);

    /**
     * 用当前有效的会话换取新 token，并刷新 Redis 中的会话有效期。
     *
     * @param accountId 当前登录用户主键，由 {@link com.mediwise.interceptor.JwtInterceptor} 写入请求域
     * @return 新签发的 token
     */
    String refreshToken(String accountId);
}
