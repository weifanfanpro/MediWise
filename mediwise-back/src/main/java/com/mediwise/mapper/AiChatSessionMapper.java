package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.AiChatSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 对话会话 Mapper，对应表 {@code ai_chat_sessions}。
 * <p>自增主键 {@code id} 同时作为会话消息表的 {@code sessionId}；列表摘要按 {@code userId} 隔离并缓存于 Redis，
 * 真实对话消息存储在 {@code conversation_messages} 表。本接口未声明自定义 SQL 方法，
 * CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除（不级联删除消息明细）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface AiChatSessionMapper extends BaseMapper<AiChatSession> {
}
