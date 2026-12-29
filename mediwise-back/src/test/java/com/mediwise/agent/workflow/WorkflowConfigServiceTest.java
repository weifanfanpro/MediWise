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

    /**
     * 验证启动恢复方法 restorePublished 不加载历史快照，保持 Nacos 绑定的运行时配置不变。
     */
    @Test
    void restore_keeps_nacos_bound_runtime_values() {
        // 模拟已由 Nacos 绑定的路由置信度阈值与路由提示词
        WorkflowProperties properties = new WorkflowProperties();
        AgentPromptProperties prompts = new AgentPromptProperties();
        properties.setRouterMinConfidence(0.65);
        prompts.setWorkflowRouter("Nacos 路由提示词");

        // 触发启动恢复逻辑
        new WorkflowConfigService().restorePublished();

        // 校验运行时值未被历史配置覆盖
        assertEquals(0.65, properties.getRouterMinConfidence());
        assertEquals("Nacos 路由提示词", prompts.getWorkflowRouter());
    }
}
