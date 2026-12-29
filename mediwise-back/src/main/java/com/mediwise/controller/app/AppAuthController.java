package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.common.util.JwtUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.dto.request.AppPasswordLoginRequest;
import com.mediwise.dto.request.AppRegisterRequest;
import com.mediwise.dto.response.LoginResponse;
import com.mediwise.dto.response.UserProfileResponse;
import com.mediwise.service.AuthService;
import com.mediwise.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

import static com.mediwise.common.constant.AppConstants.REDIS_TOKEN_PREFIX;

/**
 * App 端认证接口。
 * <p>账号密码登录。注册与登录为公开接口（见 {@link com.mediwise.config.WebMvcConfig}），
 * 其余接口需携带 {@code Authorization: Bearer <token>}。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@RestController
@RequestMapping("/api/app/auth")
@RequiredArgsConstructor
public class AppAuthController {

    /** 注册、登录与 token 刷新服务 */
    private final AuthService authService;
    /** 用户资料查询服务 */
    private final UserService userService;
    /** JWT 工具，用于读取 token 有效期配置 */
    private final JwtUtil jwtUtil;
    /** Redis 工具，退出登录时直接删除服务端会话键 */
    private final RedisUtil redisUtil;

    /**
     * 注册：账号 + 密码，成功后直接返回 token（免去二次登录）。
     *
     * @param request 注册请求（经 {@code @Valid} 校验）
     * @return 登录响应（token、有效期、用户资料）
     * @throws com.mediwise.common.exception.BizException 用户名已存在或参数不合法时抛出
     */
    @PostMapping("/register")
    public R<LoginResponse> register(@Valid @RequestBody AppRegisterRequest request) {
        return R.ok(authService.appRegister(request));
    }

    /**
     * 登录：账号 + 密码。
     *
     * @param request 登录请求（经 {@code @Valid} 校验）
     * @return 登录响应（token、有效期、用户资料）
     * @throws com.mediwise.common.exception.BizException 账号或密码错误、账号状态异常时抛出
     */
    @PostMapping("/login")
    public R<LoginResponse> login(@Valid @RequestBody AppPasswordLoginRequest request) {
        return R.ok(authService.appLogin(request));
    }

    /**
     * 刷新 token：用当前有效会话换一个新 token。
     * <p>客户端可在 token 到期前主动调用，避免用户重新输入密码。</p>
     *
     * @param request 当前请求，鉴权通过后带有用户主键属性
     * @return {@code data} 含新 {@code token} 与 {@code expiresIn}（有效期，单位秒）
     * @throws com.mediwise.common.exception.BizException 当前会话无效或已失效时抛出
     */
    @PostMapping("/refresh")
    public R<Map<String, Object>> refresh(HttpServletRequest request) {
        String accountId = CurrentUser.id(request);
        String token = authService.refreshToken(accountId);
        Map<String, Object> data = new HashMap<>(2);
        data.put("token", token);
        data.put("expiresIn", jwtUtil.getExpiration());
        return R.ok(data);
    }

    /**
     * 退出登录：删除 Redis 中的会话，使当前 token 立即失效。
     * <p>客户端在本地清除 token 的同时调用，可让服务端不再为该会话保留凭证。</p>
     *
     * @param request 当前请求，鉴权通过后带有用户主键属性
     * @return 空响应
     */
    @PostMapping("/logout")
    public R<Void> logout(HttpServletRequest request) {
        String accountId = CurrentUser.id(request);
        // 会话键按用户维度存储，删除后 Redis 中旧 token 立即失效
        redisUtil.delete(REDIS_TOKEN_PREFIX + accountId);
        return R.ok();
    }

    /**
     * 当前登录用户信息。
     * <p>出参为 {@link UserProfileResponse}，不包含密码哈希。</p>
     *
     * @param request 当前请求，鉴权通过后带有用户主键属性
     * @return 当前用户资料
     */
    @GetMapping("/me")
    public R<UserProfileResponse> me(HttpServletRequest request) {
        String accountId = CurrentUser.id(request);
        return R.ok(userService.getUserById(accountId));
    }
}
