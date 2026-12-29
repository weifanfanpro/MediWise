package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作流配置快照，草稿与已发布版本分别按固定主键存储。
 *
 * @author mediwise
 * @date 2026/12/22
 */
@Data
@TableName("ai_workflow_configs")
public class WorkflowConfigRecord {

    /** 快照类型：draft 或 published。 */
    @TableId
    private String flowKey;

    /** 节点配置与画布坐标 JSON。 */
    private String configJson;

    /** 已发布版本号，草稿固定为 0。 */
    private Integer version;

    /** 最近操作管理员。 */
    private String updatedBy;

    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
