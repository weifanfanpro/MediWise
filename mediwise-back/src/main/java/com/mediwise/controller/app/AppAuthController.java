package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.JwtUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.JwtInterceptor;
import com.mediwise.dto.request.AppPasswordLoginRequest;
import com.mediwise.dto.request.AppRegisterRequest;
import com.mediwise.dto.response.LoginResponse;
import com.mediwise.entity.User;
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

    private final AuthService authService;
    private final UserService userService;
    private final JwtUtil jwtUtil;
    private final RedisUtil redisUtil;

    /**
     * 注册：账号 + 密码，成功后直接返回 token（免去二次登录）。
     *
     * @param request 注册请求
     * @return 登录响应（token、有效期、用户资料）
     */
    @PostMapping("/register")
    public R<LoginResponse> register(@Valid @RequestBody AppRegisterRequest request) {
        return R.ok(authService.appRegister(request));
    }

    /**
     * 登录：账号 + 密码。
     *
     * @param request 登录请求
     * @return 登录响应（token、有效期、用户资料）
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
     * @return 新 token 与有效期（秒）
     */
    @PostMapping("/refresh")
    public R<Map<String, Object>> refresh(HttpServletRequest request) {
        String accountId = (String) request.getAttribute(JwtInterceptor.ATTR_USER_ID);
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
        String accountId = (String) request.getAttribute(JwtInterceptor.ATTR_USER_ID);
        redisUtil.delete(REDIS_TOKEN_PREFIX + accountId);
        return R.ok();
    }

    /**
     * 当前登录用户信息。
     * <p>入参出参均为 {@link User} 实体，其中 passwordHash 已由
     * {@link com.mediwise.service.impl.UserServiceImpl#getUserById} 置空后返回，不会泄露到客户端。</p>
     *
     * @param request 当前请求，鉴权通过后带有用户主键属性
     * @return 当前用户实体
     */
    @GetMapping("/me")
    public R<User> me(HttpServletRequest request) {
        String accountId = (String) request.getAttribute(JwtInterceptor.ATTR_USER_ID);
        return R.ok(userService.getUserById(accountId));
    }
}
