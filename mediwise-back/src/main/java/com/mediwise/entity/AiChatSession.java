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

    /** 自增主键，同时作为会话消息表的 session_id */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会话归属用户 id，对应 {@link User} 的用户 id；会话查询与操作仅限本人 */
    private String userId;

    /** 会话标题；新建时默认取首条消息前 20 个字符，可重命名，未设置时可为 null */
    private String title;

    /**
     * 历史消息列表 JSON 字符串（元素含 role、content 及可选卡片/快捷回复字段）。
     * 新会话初始化为 {@code "[]"}，新消息实际写入 {@link ConversationMessage} 与 {@link MessageInteraction} 对应表；
     * 本字段非空时仅用于旧会话一次性迁移。会话列表/重命名等摘要查询会将其置为 null。
     */
    private String messages;

    /** 会话创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近活跃/更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），追加问答或修改标题时刷新 */
    private LocalDateTime updatedAt;
}
