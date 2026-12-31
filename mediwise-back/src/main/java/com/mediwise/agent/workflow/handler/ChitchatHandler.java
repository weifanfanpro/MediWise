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

    /** 运行时对话提示词配置，提供闲聊板块的 system 指令 */
    private final AgentPromptProperties promptProperties;

    /**
     * {@inheritDoc}
     * <p>实现：固定声明闲聊与通用问答意图。</p>
     */
    @Override
    public ChatIntent intent() {
        return ChatIntent.CHITCHAT;
    }

    /**
     * {@inheritDoc}
     * <p>实现：追加闲聊系统指令，设置 {@code skipVectorRag=true} 跳过默认向量检索（闲聊不属于知识库检索范围），
     * 不读写板块状态也不直接调用模型，由主对话流程直接生成自然回答。</p>
     */
    @Override
    public ChatWorkflowDispatcher.RouteResult handle(HandlerContext context) {
        JSONObject sys = JSONUtil.createObj().set("role", "system")
                .set("content", promptProperties.getWorkflowChitchat());
        return new ChatWorkflowDispatcher.RouteResult(false, null, List.of(sys), null, null, null, true);
    }
}
