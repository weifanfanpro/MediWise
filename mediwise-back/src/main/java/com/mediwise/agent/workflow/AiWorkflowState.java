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

    /** 主键 id，数据库自增。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** AI 会话 id，与 scene 组成唯一键。 */
    private Long sessionId;

    /** 板块场景标识：drug / health / reminder，也用于路由兜底的 router。 */
    private String scene;

    /** 工作流状态 JSON 文本。 */
    private String stateJson;

    /** 状态版本号，新建为 1，每次覆盖写入递增 1。 */
    private Integer version;

    /** 主动标记过期的原因；null 表示未记录手动过期原因。 */
    private String expireReason;

    /** 最近更新方标识（处理器名或系统标识），可为 null。 */
    private String updatedBy;

    /** 强类型上下文 JSON，DB 存储实现当前与 stateJson 同步写入。 */
    private String contextJson;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最近更新时间。 */
    private LocalDateTime updatedAt;

    /** 状态过期时间，读取时仅返回 expireAt 不早于当前时间的记录。 */
    private LocalDateTime expireAt;
}
