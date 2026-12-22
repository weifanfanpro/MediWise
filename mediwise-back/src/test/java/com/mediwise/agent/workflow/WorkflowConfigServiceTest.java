package com.mediwise.agent.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.mapper.WorkflowConfigMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工作流配置草稿与发布的运行时生效回归测试。
 *
 * @author mediwise
 * @date 2026/12/22
 */
class WorkflowConfigServiceTest {

    @Test
    void draft_does_not_change_runtime_until_publish() {
        WorkflowConfigMapper mapper = mock(WorkflowConfigMapper.class);
        when(mapper.selectById(any())).thenReturn(new WorkflowConfigRecord());
        WorkflowProperties properties = new WorkflowProperties();
        AgentPromptProperties prompts = new AgentPromptProperties();
        WorkflowConfigService service = new WorkflowConfigService(
                mapper, properties, prompts, new AgentProperties(), new ObjectMapper());
        List<Map<String, Object>> nodes = List.of(Map.of("id", "router",
                "config", Map.of("minConfidence", 0.8, "fallbackPrompt", "请选择咨询方向"),
                "prompt", "新的路由提示词"));

        service.saveDraft(nodes);
        assertEquals(0.65, properties.getRouterMinConfidence());
        assertEquals("", prompts.getWorkflowRouter());

        int version = service.publish(nodes);
        assertEquals(1, version);
        assertEquals(0.8, properties.getRouterMinConfidence());
        assertEquals("新的路由提示词", prompts.getWorkflowRouter());
        verify(mapper, times(3)).updateById(any(WorkflowConfigRecord.class));
    }

    @Test
    void publish_updates_knowledge_options() {
        WorkflowConfigMapper mapper = mock(WorkflowConfigMapper.class);
        when(mapper.selectById(any())).thenReturn(new WorkflowConfigRecord());
        WorkflowProperties properties = new WorkflowProperties();
        AgentProperties agent = new AgentProperties();
        WorkflowConfigService service = new WorkflowConfigService(
                mapper, properties, new AgentPromptProperties(), agent, new ObjectMapper());

        service.publish(List.of(
                Map.of("id", "drug_qdrant", "config", Map.of("topK", 12, "similarityThreshold", 0.72)),
                Map.of("id", "health_followup", "config", Map.of("question", "继续咨询", "options", "详细说明|详细说明"))));

        assertEquals(12, agent.getRag().getTopK());
        assertEquals(0.72, agent.getRag().getSimilarityThreshold());
        assertEquals("详细说明|详细说明", properties.getHealthFollowupOptions());
        verify(mapper, times(2)).updateById(any(WorkflowConfigRecord.class));
    }
}
