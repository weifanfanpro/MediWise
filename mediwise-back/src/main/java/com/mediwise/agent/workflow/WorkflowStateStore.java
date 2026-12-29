package com.mediwise.agent.workflow;

/**
 * 工作流状态存储：按板块 + 会话保存引导 / 确认状态。
 * <p>默认 Redis；切换 {@code mediwise.agent.workflow.state-store=db} 时使用表存储。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
public interface WorkflowStateStore {

    /**
     * 读取指定板块、指定会话的待处理状态 JSON。
     *
     * @param scene     业务场景标识，如 {@code drug}、{@code health}、{@code reminder}
     * @param sessionId 会话 id
     * @return 状态 JSON 字符串；不存在或已过期时返回 {@code null}
     */
    String get(String scene, Long sessionId);

    /**
     * 保存或覆盖指定板块、指定会话的状态，并刷新过期时间。
     *
     * @param scene      业务场景标识，如 {@code drug}、{@code health}、{@code reminder}
     * @param sessionId  会话 id
     * @param stateJson  状态 JSON 字符串
     * @param ttlMinutes 过期时长（分钟），实现层按最小 1 分钟兜底
     */
    void put(String scene, Long sessionId, String stateJson, int ttlMinutes);

    /**
     * 删除指定板块、指定会话的状态，通常在流程完成或用户取消时调用。
     *
     * @param scene     业务场景标识
     * @param sessionId 会话 id
     */
    void delete(String scene, Long sessionId);
}
