package com.mediwise.agent.workflow;

/**
 * 工作流状态存储：按板块 + 会话保存引导 / 确认状态。
 * <p>默认 Redis；切换 {@code mediwise.agent.workflow.state-store=db} 时使用表存储。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
public interface WorkflowStateStore {

    String get(String scene, Long sessionId);

    void put(String scene, Long sessionId, String stateJson, int ttlMinutes);

    void delete(String scene, Long sessionId);
}
