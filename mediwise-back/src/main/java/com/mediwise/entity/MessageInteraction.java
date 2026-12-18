package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 消息 UI 交互扩展表，对应 {@code message_interactions}。 */
@Data
@TableName("message_interactions")
public class MessageInteraction {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long messageId;
    private Long sessionId;
    private String type;
    private String payloadJson;
    private LocalDateTime createdAt;
}
