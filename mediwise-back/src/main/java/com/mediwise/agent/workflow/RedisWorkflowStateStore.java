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

    private static final String PREFIX = "ai:wf:state:";
    private final RedisUtil redisUtil;

    public RedisWorkflowStateStore(RedisUtil redisUtil) {
        this.redisUtil = redisUtil;
    }

    @Override
    public String get(String scene, Long sessionId) {
        return redisUtil.get(PREFIX + scene + ":" + sessionId);
    }

    @Override
    public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) {
        redisUtil.set(PREFIX + scene + ":" + sessionId, stateJson,
                Math.max(1, ttlMinutes), TimeUnit.MINUTES);
    }

    @Override
    public void delete(String scene, Long sessionId) {
        redisUtil.delete(PREFIX + scene + ":" + sessionId);
    }
}
