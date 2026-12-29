package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.agent.workflow.AiMessageFeedback;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 消息评价反馈 Mapper，对应表 {@code ai_message_feedback}。
 * <p>本接口未声明自定义 SQL 方法，CRUD 与 Wrapper 条件查询均由 MyBatis-Plus {@link BaseMapper} 提供；
 * 主键为自增 id，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Mapper
public interface AiMessageFeedbackMapper extends BaseMapper<AiMessageFeedback> {
}
