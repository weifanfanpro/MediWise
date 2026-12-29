package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.ConversationMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 会话模型上下文消息 Mapper，对应表 {@code conversation_messages}。
 * <p>存储会话内纯文本对话消息，按 {@code sessionId} 与从 1 递增的 {@code seq} 标识会话内顺序；
 * 卡片等 UI 交互扩展拆分到 {@code message_interactions} 表。本接口未声明自定义 SQL 方法，
 * CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Mapper
public interface ConversationMessageMapper extends BaseMapper<ConversationMessage> {
}
