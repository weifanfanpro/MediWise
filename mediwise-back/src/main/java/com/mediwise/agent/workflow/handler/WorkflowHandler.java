package com.mediwise.agent.workflow.handler;

import com.mediwise.agent.workflow.ChatIntent;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;

/**
 * 工作流板块处理器：一个板块独立负责自己的状态机、上下文和回复协议。
 *
 * @author mediwise
 * @date 2026/12/18
 */
public interface WorkflowHandler {

    /**
     * 返回本处理器负责的对话意图，供分发器注册和路由匹配使用。
     *
     * @return 对应的对话意图枚举
     */
    ChatIntent intent();

    /**
     * 处理一次已进入本板块的用户请求，可自行通过 SSE 完整回复，也可返回补充指令交回主对话链路。
     *
     * @param context 当前请求的会话、消息、SSE 通道、限流及取消上下文
     * @return 路由结果；{@code handled=true} 表示板块已回复，否则由主链路继续生成回答
     */
    ChatWorkflowDispatcher.RouteResult handle(HandlerContext context);
}
