package com.mediwise.config;

import com.mediwise.interceptor.JwtInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 两套接口的鉴权划分（彼此隔离，可独立演进）：
 * <p>/api/app/**    App 端（账号密码登录），需 token；register / login 例外。<br>
 * /api/admin/**  管理后台，由各 Controller 自行校验会话。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    /** JWT 鉴权拦截器 */
    private final JwtInterceptor jwtInterceptor;

    /**
     * {@inheritDoc}
     *
     * <p>实现：将 {@link JwtInterceptor} 注册到 {@code /api/app/**}，并放行注册、登录、
     * 附近药店查询与媒体代理接口（媒体代理面向 Coil 等不带 Authorization 头的图片加载器）。
     * 管理端 {@code /api/admin/**} 不在此拦截器范围内，由各 Controller 自行校验会话。</p>
     *
     * @param registry Spring MVC 拦截器注册器
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/api/app/**")
                .excludePathPatterns(
                        // App：注册与登录无需鉴权
                        "/api/app/auth/register",
                        "/api/app/auth/login",
                        // 药店查询为公开接口
                        "/api/app/pharmacy/nearby",
                        // 媒体代理：Coil 等图片库不会带 Authorization
                        "/api/app/media/**"
                );
    }
}
