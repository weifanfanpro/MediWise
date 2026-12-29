package com.mediwise.common.util;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Redis 操作封装。
 * <p>统一在此注入 {@link StringRedisTemplate}，保证 key/value 都是可读的字符串，
 * 便于在 redis-cli 中直接排查会话（如 {@code auth:token:<用户主键>}）。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Component
@RequiredArgsConstructor
public class RedisUtil {

    /** 字符串序列化的 Redis 操作模板，由 {@link com.mediwise.config.RedisConfig} 配置 key/value 均为字符串 */
    private final StringRedisTemplate redisTemplate;

    /**
     * 写入并设置过期时间。
     *
     * @param key     Redis key
     * @param value   值
     * @param timeout 过期时长
     * @param unit    时长单位
     */
    public void set(String key, String value, long timeout, TimeUnit unit) {
        redisTemplate.opsForValue().set(key, value, timeout, unit);
    }

    /**
     * 写入且不设置过期时间，调用方需自行评估 key 的清理策略。
     *
     * @param key   Redis key
     * @param value 值
     */
    public void set(String key, String value) {
        redisTemplate.opsForValue().set(key, value);
    }

    /**
     * 读取字符串值。
     *
     * @param key Redis key
     * @return 值；key 不存在时返回 null
     */
    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    /**
     * 删除 key，登出时用它让 token 立即失效。
     *
     * @param key Redis key
     * @return 是否删除成功
     */
    public Boolean delete(String key) {
        return redisTemplate.delete(key);
    }

    /**
     * 判断 key 是否存在。
     *
     * @param key Redis key
     * @return 存在返回 true
     */
    public Boolean hasKey(String key) {
        return redisTemplate.hasKey(key);
    }

    /**
     * 原子自增 1，常用于计数与限流。
     *
     * @param key Redis key
     * @return 自增后的值
     */
    public Long increment(String key) {
        return redisTemplate.opsForValue().increment(key);
    }

    /**
     * 原子自增指定步长。
     *
     * @param key   Redis key
     * @param delta 步长，可为负数
     * @return 自增后的值
     */
    public Long increment(String key, long delta) {
        return redisTemplate.opsForValue().increment(key, delta);
    }

    /**
     * 设置 key 的过期时间。
     *
     * @param key     Redis key
     * @param timeout 过期时长
     * @param unit    时长单位
     * @return 是否设置成功
     */
    public Boolean expire(String key, long timeout, TimeUnit unit) {
        return redisTemplate.expire(key, timeout, unit);
    }

    /**
     * 查询 key 的剩余存活时间。
     *
     * @param key Redis key
     * @return 剩余秒数；-1 表示永不过期，-2 表示 key 不存在
     */
    public Long getExpire(String key) {
        return redisTemplate.getExpire(key);
    }
}
