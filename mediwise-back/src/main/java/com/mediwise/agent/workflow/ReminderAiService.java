package com.mediwise.agent.workflow;

import dev.langchain4j.service.UserMessage;

/**
 * 用药提醒设置 Agent：LangChain4j AI Service，框架自动驱动「对话 → 工具调用 → 总结」循环。
 * <p>实现代理由 LangChain4j 根据绑定的工作流对话模型与 {@link ReminderTools} 工具集动态生成。</p>
 *
 * @author mediwise
 * @date 2026/12/17
 */
public interface ReminderAiService {

    /**
     * 处理一轮用户输入；信息不足时模型会追问，信息齐全时自动调用工具完成创建。
     *
     * @param message 用户原话
     * @return 给用户的回复文本（可能含确认卡片或时间选择卡片的协议标记）
     */
    String chat(@UserMessage String message);
}
