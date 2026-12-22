package com.mediwise.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI / 依尼全部提示词，仅从 Nacos 加载
 *（Data ID：{@code mediwise-agent-prompts.yaml}；本地草稿见 {@code mediwise-back/nacos/}）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@ConfigurationProperties(prefix = "mediwise.agent.prompts")
public class AgentPromptProperties {

    /** 人设 system prompt（RAG 启用时的基础人设）。 */
    private String persona = "";

    /** RAG 回答约束。 */
    private String ragAnswer = "";

    /** 无检索命中时的兜底说明。 */
    private String noContext = "";

    /** RAG 未启用时的对话 system 兜底。 */
    private String chatSystem = "";

    /** OCR 文字整理为固定字段 JSON。 */
    private String structure = "";

    /** 联网复查：根据搜索摘要整理药品字段。 */
    private String webVerify = "";

    /** 意图路由分类提示词（工作流入口）。 */
    private String workflowRouter = "";

    /** 用药提醒设置专员的 system 提示词。 */
    private String workflowReminderSystem = "";

    /** 闲聊与通用问答的 system 提示词。 */
    private String workflowChitchat = "用户正在进行日常闲聊或通用问答。请以依尼的身份自然、友好地回应，可以聊生活、情绪、常识或一般知识，不需要拒答，也不需要强行转到医疗话题。回答简洁口语化；只有用户主动咨询用药或健康问题时，才提供相应专业建议。";
}
