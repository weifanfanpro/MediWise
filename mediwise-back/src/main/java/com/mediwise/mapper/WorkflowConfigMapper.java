package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.agent.workflow.WorkflowConfigRecord;

/**
 * 工作流配置快照 Mapper，对应表 {@code ai_workflow_configs}。
 * <p>本接口未声明自定义 SQL 方法，CRUD 与 Wrapper 条件查询均由 MyBatis-Plus {@link BaseMapper} 提供；
 * 主键为快照类型标识（{@code draft} 草稿 / {@code published} 已发布），删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/22
 */
public interface WorkflowConfigMapper extends BaseMapper<WorkflowConfigRecord> {
}
