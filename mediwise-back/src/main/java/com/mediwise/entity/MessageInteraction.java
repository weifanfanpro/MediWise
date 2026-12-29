package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息 UI 交互扩展，对应表 {@code message_interactions}；承载不适合放入模型纯文本上下文的卡片与快捷回复。
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Data
@TableName("message_interactions")
public class MessageInteraction {
    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的会话消息 id，对应 {@code conversation_messages.id}（通常指向 assistant 消息）；列允许 null */
    private Long messageId;

    /** 所属 AI 会话 id，对应 {@code ai_chat_sessions.id}，用于分页时批量查出交互扩展 */
    private Long sessionId;

    /** 扩展类型：drug_card 药品卡片 / quick_reply 快捷追问选项 */
    private String type;

    /** 扩展负载 JSON 字符串：drug_card 为卡片对象；quick_reply 为含 question 与 options 数组的对象 */
    private String payloadJson;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），数据库默认当前时间 */
    private LocalDateTime createdAt;
}
