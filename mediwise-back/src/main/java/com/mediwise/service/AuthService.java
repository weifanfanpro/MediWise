package com.mediwise.service;

import com.mediwise.dto.request.AppPasswordLoginRequest;
import com.mediwise.dto.request.AppRegisterRequest;
import com.mediwise.dto.response.LoginResponse;

/**
 * 认证服务：App 账号密码注册、登录与会话续期。
 * <p>用户主键格式为 {@code app_<账号>}（账号统一转小写）。
 * 登录成功后把 JWT 写入 Redis（{@code auth:token:<用户主键>}），与请求中的 token 比对，形成单点登录——同一账号再次登录或刷新 token 会使旧 token 立即失效。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
public interface AuthService {

    /**
     * App 端注册：账号 + 密码建号，注册成功后直接签发登录 token（免去二次登录）。
     * <p>账号去首尾空白并转小写存储，主键为 {@code app_<小写账号>}；默认昵称回落为账号、性别默认 0（未设置）、状态 {@code active}；
     * 同一事务内初始化积分钱包（主键等于用户主键，赠送初始积分 1000）。校验 Bean Validation 由控制器层完成。</p>
     *
     * @param request 注册请求：账号 4-32 位字母/数字/下划线，密码 6-32 位，昵称可选（为空用账号兜底）
     * @return 登录响应，包含 token、有效期（秒）与用户资料摘要（不含密码哈希）
     * @throws com.mediwise.common.exception.BizException 账号已存在（含并发注册命中唯一索引回退，{@code ACCOUNT_ALREADY_REGISTERED}）时抛出并回滚用户与钱包写入
     */
    LoginResponse appRegister(AppRegisterRequest request);

    /**
     * App 端账号密码登录，更新最近登录时间并签发 token。
     * <p>账号不存在与密码错误返回同一句提示，避免被用来探测账号是否注册；账号禁用提示在密码校验通过后才返回。</p>
     *
     * @param request 登录请求（账号会自动去首尾空白并转小写，密码为明文由服务端校验哈希）
     * @return 登录响应，包含 token、有效期（秒）与用户资料；副作用：覆盖 Redis 单点 token，使旧设备 token 失效
     * @throws com.mediwise.common.exception.BizException 账号或密码错误（{@code ACCOUNT_PASSWORD_ERROR}）、账号状态为 disabled 被禁用（{@code ACCOUNT_BANNED}）时抛出
     */
    LoginResponse appLogin(AppPasswordLoginRequest request);

    /**
     * 用当前有效的会话换取新 JWT token，并覆盖 Redis 中的会话记录、重置为完整有效期。
     * <p>本方法不重复校验旧 token 是否有效（由 JwtInterceptor 前置完成）；签发后旧 token 即使 JWT 签名未过期也会因 Redis 比对失败而失效。</p>
     *
     * @param accountId 当前登录用户主键（{@code app_<账号>}），由 {@link com.mediwise.interceptor.JwtInterceptor} 写入请求域
     * @return 新签发的 JWT token
     */
    String refreshToken(String accountId);
}
