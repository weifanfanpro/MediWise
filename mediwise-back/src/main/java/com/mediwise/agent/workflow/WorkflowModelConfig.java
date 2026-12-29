package com.mediwise.agent.workflow;

import com.mediwise.config.AiProperties;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 工作流专用的 LangChain4j ChatModel：意图识别用轻量低温模型，提醒 Agent 用对话模型。
 * <p>DeepSeek 为 OpenAI 兼容协议；LangChain4j 会自行拼接 {@code /chat/completions}，
 * 故 baseUrl 需补全到 {@code /v1}。所有模型客户端统一由本配置与 RAG 条件配置显式装配。</p>
 *
 * @author mediwise
 * @date 2026/12/17
 */
@Configuration
public class WorkflowModelConfig {

    /** 意图识别：轻量模型 + 低温，追求分类稳定 */
    @Bean
    @Qualifier("workflowRouterChatModel")
    public OpenAiChatModel workflowRouterChatModel(AiProperties aiProperties,
                                                   WorkflowProperties workflowProperties) {
        return OpenAiChatModel.builder()
                .baseUrl(deepSeekBaseUrl(aiProperties))
                .apiKey(aiProperties.getDeepseekApiKey())
                .modelName(workflowProperties.getRouterModel())
                .temperature(0.0)
                .timeout(Duration.ofMillis(Math.max(10_000, workflowProperties.getRouterTimeoutMs())))
                .maxTokens(500)
                .build();
    }

    /** 提醒设置 Agent：对话模型，支持工具调用 */
    @Bean
    @Qualifier("workflowAgentChatModel")
    public OpenAiChatModel workflowAgentChatModel(AiProperties aiProperties) {
        return OpenAiChatModel.builder()
                .baseUrl(deepSeekBaseUrl(aiProperties))
                .apiKey(aiProperties.getDeepseekApiKey())
                .modelName(aiProperties.getDeepseekModel())
                .temperature(0.3)
                .timeout(Duration.ofMillis(Math.max(30_000, aiProperties.getChatTimeoutMs())))
                .maxTokens(2000)
                .build();
    }

    private static String deepSeekBaseUrl(AiProperties aiProperties) {
        String base = aiProperties.getDeepseekBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.endsWith("/v1") ? base : base + "/v1";
    }
}
