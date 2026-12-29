package com.mediwise.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 拦截器：启用 MySQL 分页插件。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * 配置 MyBatis-Plus 核心拦截器，加入 MySQL 方言的分页拦截器。
     * <p>启用后 {@code Page} 查询自动拼接 {@code LIMIT} 并执行总数 COUNT 查询，无需手写分页 SQL。</p>
     *
     * @return MyBatis-Plus 拦截器 Bean
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
