package com.mediwise.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 依尼提示词配置，对应 {@code agent/mediwise-agent-prompts.yaml}
 *（Nacos Data ID 建议：mediwise-agent-prompts.yaml）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@ConfigurationProperties(prefix = "mediwise.agent.prompts")
public class AgentPromptProperties {

    /** 人设 system prompt。 */
    private String persona = "";

    /** RAG 回答约束。 */
    private String ragAnswer = "";

    /** 无检索命中时的兜底说明。 */
    private String noContext = "";
}
