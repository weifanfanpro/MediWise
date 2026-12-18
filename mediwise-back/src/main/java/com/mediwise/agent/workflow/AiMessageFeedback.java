package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户消息反馈，对应 {@code ai_message_feedback}。 */
@Data
@TableName("ai_message_feedback")
public class AiMessageFeedback {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long messageId;
    private Long sessionId;
    private String userId;
    /** 1 赞 / -1 踩 */
    private Integer vote;
    private String reason;
    private LocalDateTime createdAt;
}
