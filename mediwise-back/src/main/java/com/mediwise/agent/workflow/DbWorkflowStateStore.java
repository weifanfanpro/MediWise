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

    /** 工作流状态表 Mapper。 */
    private final AiWorkflowStateMapper mapper;

    /**
     * 构造 DB 工作流状态存储。
     *
     * @param mapper 工作流状态表 Mapper
     */
    public DbWorkflowStateStore(AiWorkflowStateMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * {@inheritDoc}
     * <p>实现：按 session_id 与 scene 查询 ai_workflow_states，附加 expire_at 不早于当前时间的条件。</p>
     *
     * @param scene     板块场景标识
     * @param sessionId 会话 id
     * @return 状态 JSON；记录不存在或 expire_at 早于当前时间时返回 null
     */
    @Override
    public String get(String scene, Long sessionId) {
        AiWorkflowState row = mapper.selectOne(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene)
                .ge(AiWorkflowState::getExpireAt, LocalDateTime.now())
                .last("limit 1"));
        return row == null ? null : row.getStateJson();
    }

    /**
     * {@inheritDoc}
     * <p>实现：同一 (session_id, scene) 复用已有行，版本号加 1（原值为 null 时置 1）并清空过期原因；
     * context_json 与 state_json 同步写入，updated_by 固定记为 WorkflowHandler。写入非原子读改写，依赖唯一键 uk_session_scene 防重复。</p>
     *
     * @param scene      板块场景标识
     * @param sessionId  会话 id
     * @param stateJson  状态 JSON 文本
     * @param ttlMinutes 有效时长（分钟），小于 1 时按 1 分钟处理
     */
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
            // 覆盖更新时递增版本并清除旧的主动过期标记，保证新状态可正常读取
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

    /**
     * {@inheritDoc}
     * <p>实现：按 session_id 与 scene 物理删除 ai_workflow_states 中的匹配行。</p>
     *
     * @param scene     板块场景标识
     * @param sessionId 会话 id
     */
    @Override
    public void delete(String scene, Long sessionId) {
        mapper.delete(new LambdaQueryWrapper<AiWorkflowState>()
                .eq(AiWorkflowState::getSessionId, sessionId)
                .eq(AiWorkflowState::getScene, scene));
    }

    /**
     * 将指定状态标记为立即过期而非物理删除，保留审计上下文。
     * <p>实现：把 expire_at 更新为当前时间并记录 expire_reason，后续 get 会因过期时间判断不再返回该行。</p>
     *
     * @param scene     板块场景标识
     * @param sessionId 会话 id
     * @param reason    过期原因说明，写入 expire_reason 字段
     */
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
