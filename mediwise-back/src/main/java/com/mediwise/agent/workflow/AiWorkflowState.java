package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作流上下文表（可选 DB 状态存储），对应 {@code ai_workflow_states}。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Data
@TableName("ai_workflow_states")
public class AiWorkflowState {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会话 id */
    private Long sessionId;

    /** 板块场景：drug / health / reminder */
    private String scene;

    /** 状态 JSON */
    private String stateJson;

    /** 状态版本 */
    private Integer version;

    /** 过期原因 */
    private String expireReason;

    /** 更新方（处理器名 / 系统） */
    private String updatedBy;

    /** 强类型上下文 JSON */
    private String contextJson;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 过期时间 */
    private LocalDateTime expireAt;
}
