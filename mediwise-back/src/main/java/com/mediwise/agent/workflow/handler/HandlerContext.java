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

    String userId;
    AiChatSession session;
    AiChatSendRequest request;
    ChatWorkflowDispatcher.WorkflowEmitter emitter;
    AtomicBoolean cancelled;
    int reqMsgId;
    int respMsgId;
    String rateKey;
    String rateCountBefore;
    /** 意图识别出的药品名，供药品咨询板块使用 */
    String drugNameHint;

    public Long sessionId() {
        return session.getId();
    }

    public String message() {
        return request.getMessage() == null ? "" : request.getMessage().trim();
    }

    public JSONObject jsonState(String scene, WorkflowStateStore stateStore) {
        String raw = stateStore.get(scene, sessionId());
        return cn.hutool.json.JSONUtil.parseObj(raw == null ? "{}" : raw);
    }
}
