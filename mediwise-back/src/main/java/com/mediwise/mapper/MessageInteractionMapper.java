package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MessageInteraction;
import org.apache.ibatis.annotations.Mapper;

/**
 * 消息 UI 交互扩展 Mapper，对应表 {@code message_interactions}。
 * <p>存储不适合放入模型文本上下文的药品卡片（{@code drug_card}）与快捷追问（{@code quick_reply}），
 * 通过 {@code messageId} 或 {@code sessionId} 关联会话消息。本接口未声明自定义 SQL 方法，
 * CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Mapper
public interface MessageInteractionMapper extends BaseMapper<MessageInteraction> {
}
