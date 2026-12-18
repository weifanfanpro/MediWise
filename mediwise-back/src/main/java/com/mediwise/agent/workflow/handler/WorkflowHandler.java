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

    ChatIntent intent();

    ChatWorkflowDispatcher.RouteResult handle(HandlerContext context);
}
