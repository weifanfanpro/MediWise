package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 闲聊与通用问答处理器，使用当前运行时对话提示词。
 *
 * @author mediwise
 * @date 2026/12/22
 */
@Component
@RequiredArgsConstructor
public class ChitchatHandler implements WorkflowHandler {

    private final AgentPromptProperties promptProperties;

    /** {@inheritDoc} */
    @Override
    public ChatIntent intent() {
        return ChatIntent.CHITCHAT;
    }

    /**
     * {@inheritDoc}
     * <p>实现：追加闲聊系统指令，不设置板块状态，由主对话流程继续调用模型。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        JSONObject sys = JSONUtil.createObj().set("role", "system")
                .set("content", promptProperties.getWorkflowChitchat());
        return new ChatWorkflowDispatcher.RouteResult(false, null, List.of(sys), null);
    }
}
