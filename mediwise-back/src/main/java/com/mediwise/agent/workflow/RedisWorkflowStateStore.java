package com.mediwise.agent.workflow;

import com.mediwise.common.util.RedisUtil;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Redis 版工作流状态存储（默认）。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Component
@ConditionalOnProperty(name = "mediwise.agent.workflow.state-store", havingValue = "redis", matchIfMissing = true)
public class RedisWorkflowStateStore implements WorkflowStateStore {

    /** Redis key 前缀，完整 key 为 {@code ai:wf:state:{scene}:{sessionId}}。 */
    private static final String PREFIX = "ai:wf:state:";
    /** Redis 读写工具。 */
    private final RedisUtil redisUtil;

    /**
     * 构造 Redis 工作流状态存储。
     *
     * @param redisUtil Redis 读写工具
     */
    public RedisWorkflowStateStore(RedisUtil redisUtil) {
        this.redisUtil = redisUtil;
    }

    /**
     * {@inheritDoc}
     * <p>实现：按 {@code ai:wf:state:{scene}:{sessionId}} 查询字符串，不存在或已过期返回 {@code null}。</p>
     */
    @Override
    public String get(String scene, Long sessionId) {
        return redisUtil.get(PREFIX + scene + ":" + sessionId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：写入 Redis 字符串并设置过期时间，单位分钟；{@code ttlMinutes} 小于 1 时按 1 分钟写入。</p>
     */
    @Override
    public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) {
        redisUtil.set(PREFIX + scene + ":" + sessionId, stateJson,
                Math.max(1, ttlMinutes), TimeUnit.MINUTES);
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接物理删除对应 Redis key，key 不存在时静默忽略。</p>
     */
    @Override
    public void delete(String scene, Long sessionId) {
        redisUtil.delete(PREFIX + scene + ":" + sessionId);
    }
}
