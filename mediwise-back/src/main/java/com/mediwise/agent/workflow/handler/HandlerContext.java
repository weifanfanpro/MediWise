package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowStateStore;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import lombok.Builder;
import lombok.Value;
import lombok.experimental.Accessors;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 板块处理器上下文：一次路由中的会话、请求、SSE 通道与限流信息。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Value
@Builder
@Accessors(fluent = true)
public class HandlerContext {

    /** 当前用户 ID，用于权限归属校验、限流键拼接及链路追踪 */
    String userId;
    /** 当前会话实体，提供会话主键、标题等信息 */
    AiChatSession session;
    /** 本轮聊天请求参数，包含原始消息及可选药品库入口 ID */
    AiChatSendRequest request;
    /** 工作流 SSE 输出通道，用于发送命名事件和数据帧 */
    ChatWorkflowDispatcher.WorkflowEmitter emitter;
    /** 流式回复取消标记；为 true 时不再向客户端推送新内容 */
    AtomicBoolean cancelled;
    /** 本轮用户请求消息 ID，用于 SSE 消息关联 */
    int reqMsgId;
    /** 本轮助手回复消息 ID，用于 SSE 响应标识 */
    int respMsgId;
    /** Redis 限流计数键 */
    String rateKey;
    /** 本轮递增前的限流计数快照；为 null 表示本轮前无计数，回复后需设置 1 分钟过期时间 */
    String rateCountBefore;
    /** 意图识别出的药品名提示；可能为 null 或空串，供药品咨询板块优先检索 */
    String drugNameHint;

    /** 多轮澄清汇总出的完整需求背景；可空，非空时供 handler 还原短回复语境且不覆盖用户原始 message */
    String contextSummary;

    /**
     * 获取当前会话主键。
     *
     * @return 会话 ID
     */
    public Long sessionId() {
        return session.getId();
    }

    /**
     * 获取去除首尾空白后的用户消息；原始消息为 null 时返回空串。
     *
     * @return 已去除首尾空白的非 null 字符串
     */
    public String message() {
        return request.getMessage() == null ? "" : request.getMessage().trim();
    }

    /**
     * 读取指定场景的工作流状态并解析为 JSON；状态不存在时返回空对象。
     *
     * @param scene      场景标识
     * @param stateStore 工作流状态存储
     * @return 非 null 的 JSON 状态对象
     */
    public JSONObject jsonState(String scene, WorkflowStateStore stateStore) {
        String raw = stateStore.get(scene, sessionId());
        return cn.hutool.json.JSONUtil.parseObj(raw == null ? "{}" : raw);
    }
}
