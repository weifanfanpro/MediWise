package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作流埋点事件，对应 {@code ai_workflow_traces}。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Data
@TableName("ai_workflow_traces")
public class AiWorkflowTrace {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String userId;

    private Long sessionId;

    /** 当前板块意图 */
    private String intent;

    /** 事件类型：INTENT / DRUG_CANDIDATES / DRUG_CONFIRM / GUIDE_STEP / REMINDER_PROPOSED / REMINDER_CONFIRMED / TOOL_CALL */
    private String eventType;

    /** 事件值：如候选数、确认结果、工具名 */
    private String eventValue;

    /** 详细 JSON 或文本 */
    private String detail;

    /** 路由耗时（仅 INTENT 事件有效） */
    private Long durationMs;

    private LocalDateTime createdAt;
}
