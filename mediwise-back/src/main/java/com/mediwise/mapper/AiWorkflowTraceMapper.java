package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.agent.workflow.AiWorkflowTrace;

/**
 * 工作流埋点事件 Mapper，对应表 {@code ai_workflow_traces}。
 * <p>记录工作流节点与大模型调用的链路追踪数据（如耗时、token 用量、成败状态）。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
public interface AiWorkflowTraceMapper extends BaseMapper<AiWorkflowTrace> {
}
