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

    /** 主键 id，数据库自增。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 触发事件的用户 id，可为 null。 */
    private String userId;

    /** 所属 AI 会话 id，可为 null。 */
    private Long sessionId;

    /** 当前板块意图（ChatIntent 枚举名，也包含 MIXED、LLM 等汇总标识）。 */
    private String intent;

    /** 事件类型：INTENT / DRUG_CANDIDATES / DRUG_CONFIRM / GUIDE_STEP / REMINDER_PROPOSED / REMINDER_CONFIRMED / TOOL_CALL / ROUTER_CONFIDENCE / ROUTER_FALLBACK / LLM_CALL 等 */
    private String eventType;

    /** 事件值：如 HANDLED / PASS、候选数、确认结果、工具名或模型名，最长 255 字符。 */
    private String eventValue;

    /** 事件附加详情，存 JSON 或文本，可为 null。 */
    private String detail;

    /** 路由耗时，单位毫秒（仅 INTENT 事件设置），其余事件可为 null。 */
    private Long durationMs;

    /** 事件落库时间，默认取数据库当前时间。 */
    private LocalDateTime createdAt;
}
