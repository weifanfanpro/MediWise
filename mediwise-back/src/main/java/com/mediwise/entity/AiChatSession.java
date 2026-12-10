package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 对话会话，对应表 {@code ai_chat_sessions}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("ai_chat_sessions")
public class AiChatSession {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户 id */
    private String userId;

    /** 会话标题 */
    private String title;

    /** 消息列表 JSON */
    private String messages;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}