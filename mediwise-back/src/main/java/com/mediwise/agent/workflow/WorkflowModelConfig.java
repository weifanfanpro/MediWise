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

    /**
     * 意图识别：轻量模型 + 低温，追求分类稳定。
     * <p>temperature 固定 0.0，最大输出 500 token，超时时间取配置值与 10000ms 的较大者；
     * {@code routerJsonMode} 开启时设置 JSON mode 约束模型只输出 JSON 对象。</p>
     *
     * @param aiProperties       全局 AI 配置（提供 DeepSeek baseUrl 与 API Key）
     * @param workflowProperties 工作流配置（提供意图识别模型名与超时毫秒数）
     * @return 带 {@code workflowRouterChatModel} 限定名的意图识别模型客户端
     */
    @Bean
    @Qualifier("workflowRouterChatModel")
    public OpenAiChatModel workflowRouterChatModel(AiProperties aiProperties,
                                                   WorkflowProperties workflowProperties) {
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                .baseUrl(deepSeekBaseUrl(aiProperties))
                .apiKey(aiProperties.getDeepseekApiKey())
                .modelName(workflowProperties.getRouterModel())
                .temperature(0.0)
                .timeout(Duration.ofMillis(Math.max(10_000, workflowProperties.getRouterTimeoutMs())))
                .maxTokens(500);
        if (workflowProperties.isRouterJsonMode()) {
            builder.responseFormat("json_object");
        }
        return builder.build();
    }

    /**
     * 提醒设置 Agent：对话模型，支持工具调用。
     * <p>temperature 固定 0.3，最大输出 2000 token；单次模型调用超时取 {@code agentTimeoutMs}（默认 45 秒，最小 10 秒），
     * 不再沿用 SSE 长对话超时（5 分钟）导致工具循环卡住用户请求线程。</p>
     *
     * @param aiProperties       全局 AI 配置（提供 DeepSeek baseUrl、API Key 与模型名）
     * @param workflowProperties 工作流配置（提供提醒 Agent 专用超时毫秒数）
     * @return 带 {@code workflowAgentChatModel} 限定名的提醒 Agent 对话模型客户端
     */
    @Bean
    @Qualifier("workflowAgentChatModel")
    public OpenAiChatModel workflowAgentChatModel(AiProperties aiProperties, WorkflowProperties workflowProperties) {
        return OpenAiChatModel.builder()
                .baseUrl(deepSeekBaseUrl(aiProperties))
                .apiKey(aiProperties.getDeepseekApiKey())
                .modelName(aiProperties.getDeepseekModel())
                .temperature(0.3)
                .timeout(Duration.ofMillis(Math.max(10_000, workflowProperties.getAgentTimeoutMs())))
                .maxTokens(2000)
                .build();
    }

    /**
     * 规范化 DeepSeek API 根地址：去除末尾多余斜杠，并保证以 {@code /v1} 结尾。
     *
     * @param aiProperties 全局 AI 配置
     * @return 形如 {@code https://api.deepseek.com/v1} 的 baseUrl
     */
    private static String deepSeekBaseUrl(AiProperties aiProperties) {
        String base = aiProperties.getDeepseekBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        // LangChain4j OpenAI 客户端只拼接 /chat/completions，需确保路径包含 /v1
        return base.endsWith("/v1") ? base : base + "/v1";
    }
}
