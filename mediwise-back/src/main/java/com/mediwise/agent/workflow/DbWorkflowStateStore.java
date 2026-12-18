package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.mapper.AiWorkflowStateMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * DB 版工作流状态存储。
 * <p>需要先在数据库执行 sql/init_ai_workflow_states.sql，
 * 并配置 {@code mediwise.agent.workflow.state-store=db}。</p>
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Component
@ConditionalOnProperty(name = "mediwise.agent.workflow.state-store", havingValue = "db")
public class DbWorkflowStateStore implements WorkflowStateStore {

    private final AiWorkflowStateMapper mapper;

    public DbWorkflowStateStore(AiWorkflowStateMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String get(String scene, Long sessionId) {
        AiWorkflowState row = mapper.selectOne(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene)
                .ge(AiWorkflowState::getExpireAt, LocalDateTime.now())
                .last("limit 1"));
        return row == null ? null : row.getStateJson();
    }

    @Override
    public void put(String scene, Long sessionId, String stateJson, int ttlMinutes) {
        LocalDateTime now = LocalDateTime.now();
        AiWorkflowState row = mapper.selectOne(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene)
                .last("limit 1"));
        if (row == null) {
            row = new AiWorkflowState();
            row.setSessionId(sessionId);
            row.setScene(scene);
            row.setCreatedAt(now);
            row.setVersion(1);
        } else {
            row.setVersion(row.getVersion() == null ? 1 : row.getVersion() + 1);
            row.setExpireReason(null);
        }
        row.setStateJson(stateJson);
        row.setContextJson(stateJson);
        row.setUpdatedBy("WorkflowHandler");
        row.setUpdatedAt(now);
        row.setExpireAt(now.plusMinutes(Math.max(1, ttlMinutes)));
        if (row.getId() == null) {
            mapper.insert(row);
        } else {
            mapper.updateById(row);
        }
    }

    @Override
    public void delete(String scene, Long sessionId) {
        mapper.delete(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene));
    }

    /** 标记过期为过期而非物理删除，保留审计上下文。 */
    public void expire(String scene, Long sessionId, String reason) {
        AiWorkflowState row = mapper.selectOne(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene)
                .last("limit 1"));
        if (row != null) {
            row.setExpireReason(reason);
            row.setExpireAt(LocalDateTime.now());
            row.setUpdatedAt(LocalDateTime.now());
            mapper.updateById(row);
        }
    }
}
