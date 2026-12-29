package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户对 AI 回复消息的评价反馈，对应 {@code ai_message_feedback} 表。
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Data
@TableName("ai_message_feedback")
public class AiMessageFeedback {
    /** 主键 id，数据库自增。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 被评价的 AI 消息 id，可为 null。 */
    private Long messageId;

    /** 所属 AI 会话 id，可为 null。 */
    private Long sessionId;

    /** 提交反馈的用户 id，可为 null。 */
    private String userId;

    /** 评价结果：1 赞，-1 踩。 */
    private Integer vote;

    /** 用户填写的反馈原因或标签说明，最长 500 字符，可为 null。 */
    private String reason;

    /** 反馈创建时间，默认取数据库当前时间。 */
    private LocalDateTime createdAt;
}
