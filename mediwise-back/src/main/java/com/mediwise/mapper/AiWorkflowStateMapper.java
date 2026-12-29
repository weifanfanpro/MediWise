package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.agent.workflow.AiWorkflowState;

/**
 * 工作流上下文状态 Mapper，对应表 {@code ai_workflow_states}。
 * <p>保存多轮对话工作流的中间状态与上下文快照，供跨轮次恢复流程。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
public interface AiWorkflowStateMapper extends BaseMapper<AiWorkflowState> {
}
