package com.mediwise.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * 全局 CORS 过滤器，允许 App / 管理端跨域并暴露 Authorization 头。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Configuration
public class CorsConfig {

    /**
     * 注册全局 CORS 过滤器 Bean，作用于所有路径。
     * <p>允许任意来源模式（配合 {@code allowCredentials=true} 需用 {@code allowedOriginPattern} 回显来源）
     * 与任意方法/请求头，并向前端 JS 暴露 {@code Authorization} 响应头以便管理端读取新凭证。</p>
     *
     * @return 配置好的跨域过滤器
     */
    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.addAllowedOriginPattern("*");
        config.setAllowCredentials(true);
        config.addAllowedMethod("*");
        config.addAllowedHeader("*");
        config.addExposedHeader("Authorization");

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}
