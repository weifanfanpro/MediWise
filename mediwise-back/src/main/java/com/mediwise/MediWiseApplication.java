package com.mediwise;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.config.AiProperties;
import com.mediwise.config.MapProperties;
import com.mediwise.config.ReminderProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * MediWise 后端 Spring Boot 启动入口：扫描 Mapper、启用定时任务与业务配置属性绑定。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@SpringBootApplication(excludeName = {
        // 缺 Embedding Key / 未开 RAG 时，禁止 Spring AI 自动装配拖垮启动
        "org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration",
        "org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration",
        "org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreAutoConfiguration"
})
@MapperScan("com.mediwise.mapper")
@EnableScheduling
@EnableConfigurationProperties({
        ReminderProperties.class,
        MapProperties.class,
        AiProperties.class,
        AgentProperties.class,
        AgentPromptProperties.class,
        WorkflowProperties.class
})
public class MediWiseApplication {
    public static void main(String[] args) {
        SpringApplication.run(MediWiseApplication.class, args);
    }
}
