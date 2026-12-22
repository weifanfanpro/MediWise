package com.mediwise.agent.workflow;

import com.mediwise.agent.config.AgentPromptProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 工作流配置只读回归：启动恢复不得改写 Nacos 已绑定的运行时值。
 *
 * @author mediwise
 * @date 2026/12/22
 */
class WorkflowConfigServiceTest {

    @Test
    void restore_keeps_nacos_bound_runtime_values() {
        WorkflowProperties properties = new WorkflowProperties();
        AgentPromptProperties prompts = new AgentPromptProperties();
        properties.setRouterMinConfidence(0.65);
        prompts.setWorkflowRouter("Nacos 路由提示词");

        new WorkflowConfigService().restorePublished();

        assertEquals(0.65, properties.getRouterMinConfidence());
        assertEquals("Nacos 路由提示词", prompts.getWorkflowRouter());
    }
}
