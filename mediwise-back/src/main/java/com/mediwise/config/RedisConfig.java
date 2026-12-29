package com.mediwise.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * {@link StringRedisTemplate} 使用字符串序列化，供缓存与限流等场景。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Configuration
public class RedisConfig {

    /**
     * 显式配置字符串序列化的 {@link StringRedisTemplate}，key、value 及 hash 的 field/value 均用 UTF-8 字符串序列化。
     * <p>避免默认 JDK 序列化在 Redis 中产生二进制字节，便于在 redis-cli 中直接读取会话、限流计数和缓存值。</p>
     *
     * @param factory Spring Boot 自动配置的 Redis 连接工厂
     * @return 完成属性初始化（{@code afterPropertiesSet}）的字符串 Redis 模板
     */
    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory factory) {
        StringRedisTemplate template = new StringRedisTemplate();
        template.setConnectionFactory(factory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(new StringRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }
}
