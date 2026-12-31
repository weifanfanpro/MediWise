package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 会话中的单条模型上下文消息，对应表 {@code conversation_messages}；卡片与快捷回复拆分到消息交互表。
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Data
@TableName("conversation_messages")
public class ConversationMessage {
    /** 自增主键，供 UI 交互扩展关联 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属会话 id，对应 {@code ai_chat_sessions.id}，与 seq 共同建索引 */
    private Long sessionId;

    /** 消息角色：当前新增为 user 或 assistant；旧数据迁移保留原非空角色字符串 */
    private String role;

    /** 消息正文（纯文本），供界面展示与模型上下文读取；数据库非空，源内容为空时写入空串 */
    private String content;

    /** 会话内消息序号，从 1 开始单调递增，用于历史排序与分页 */
    private Integer seq;

    /** 消息状态：COMPLETE 正常完成（默认）/ INTERRUPTED 流式中断产生的不完整回复 / FAILED 生成失败 */
    private String status = "COMPLETE";

    /** 消息写入时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），数据库默认当前时间 */
    private LocalDateTime createdAt;
}
