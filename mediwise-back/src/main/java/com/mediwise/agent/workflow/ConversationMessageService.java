package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.ConversationMessage;
import com.mediwise.entity.MessageInteraction;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.ConversationMessageMapper;
import com.mediwise.mapper.MessageInteractionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 会话消息服务：模型消息存 conversation_messages，卡片/选项等 UI 扩展存 message_interactions。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConversationMessageService {

    private final ConversationMessageMapper messageMapper;
    private final MessageInteractionMapper interactionMapper;
    private final AiChatSessionMapper sessionMapper;
    private final RedisUtil redisUtil;

    /** 追加一轮问答 + UI 交互扩展；同时刷新会话更新时间。 */
    public synchronized void appendExchange(AiChatSession session,
                                            String userText,
                                            String assistantText,
                                            JSONObject drugCard,
                                            JSONObject quickReply) {
        Long sessionId = session.getId();
        int seq = nextSeq(sessionId);
        insertMessage(sessionId, "user", userText, seq++);
        long assistantId = insertMessage(sessionId, "assistant", assistantText, seq);
        if (drugCard != null) {
            saveInteraction(sessionId, assistantId, "drug_card", drugCard.toString());
        }
        if (quickReply != null) {
            saveInteraction(sessionId, assistantId, "quick_reply", quickReply.toString());
        }
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        redisUtil.delete("ai:chat:sessions:" + session.getUserId());
    }

    /** 单调递增 seq。 */
    private int nextSeq(Long sessionId) {
        ConversationMessage last = messageMapper.selectOne(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit 1"));
        return last == null || last.getSeq() == null ? 1 : last.getSeq() + 1;
    }

    private long insertMessage(Long sessionId, String role, String content, int seq) {
        ConversationMessage msg = new ConversationMessage();
        msg.setSessionId(sessionId);
        msg.setRole(role);
        msg.setContent(content == null ? "" : content);
        msg.setSeq(seq);
        msg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(msg);
        return msg.getId();
    }

    private void saveInteraction(Long sessionId, Long messageId, String type, String payloadJson) {
        MessageInteraction it = new MessageInteraction();
        it.setSessionId(sessionId);
        it.setMessageId(messageId);
        it.setType(type);
        it.setPayloadJson(payloadJson);
        it.setCreatedAt(LocalDateTime.now());
        interactionMapper.insert(it);
    }

    /** 分页读取（从最新往前取 offset/limit，页内按时间正序），组装为 App 原协议 JSON。 */
    public JSONArray page(Long sessionId, int offset, int limit) {
        migrateLegacyIfNeeded(sessionId);
        int safeLimit = Math.min(50, Math.max(1, limit));
        int safeOffset = Math.max(0, offset);
        List<ConversationMessage> rows = messageMapper.selectList(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit " + safeOffset + "," + safeLimit));
        rows.sort(Comparator.comparing(ConversationMessage::getSeq));
        return toJsonArray(sessionId, rows);
    }

    public int count(Long sessionId) {
        return Math.toIntExact(messageMapper.selectCount(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)));
    }

    /** 给模型用的最近历史消息（仅 role/content）。 */
    public JSONArray modelHistory(Long sessionId, int limit) {
        migrateLegacyIfNeeded(sessionId);
        List<ConversationMessage> rows = messageMapper.selectList(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit " + Math.max(1, limit)));
        rows.sort(Comparator.comparing(ConversationMessage::getSeq));
        JSONArray arr = JSONUtil.createArray();
        for (ConversationMessage row : rows) {
            arr.put(JSONUtil.createObj().set("role", row.getRole()).set("content", row.getContent()));
        }
        return arr;
    }

    private JSONArray toJsonArray(Long sessionId, List<ConversationMessage> rows) {
        JSONArray result = JSONUtil.createArray();
        if (rows.isEmpty()) {
            return result;
        }
        List<Long> ids = rows.stream().map(ConversationMessage::getId).toList();
        List<MessageInteraction> interactions = interactionMapper.selectList(
                new LambdaQueryWrapper<MessageInteraction>()
                        .eq(MessageInteraction::getSessionId, sessionId)
                        .in(MessageInteraction::getMessageId, ids));
        Map<Long, List<MessageInteraction>> byMessage = new HashMap<>();
        for (MessageInteraction it : interactions) {
            byMessage.computeIfAbsent(it.getMessageId(), k -> new ArrayList<>()).add(it);
        }
        for (ConversationMessage row : rows) {
            JSONObject json = JSONUtil.createObj().set("role", row.getRole()).set("content", row.getContent());
            for (MessageInteraction it : byMessage.getOrDefault(row.getId(), List.of())) {
                if ("drug_card".equals(it.getType())) {
                    json.set("drugCard", JSONUtil.parseObj(it.getPayloadJson()));
                } else if ("quick_reply".equals(it.getType())) {
                    JSONObject qr = JSONUtil.parseObj(it.getPayloadJson());
                    json.set("quickReplyQuestion", qr.getStr("question"));
                    json.set("quickReplies", qr.getJSONArray("options"));
                }
            }
            result.put(json);
        }
        return result;
    }

    /** 旧会话迁移：session.messages 有值且消息表为空时，解析并写入双表。 */
    public synchronized void migrateLegacyIfNeeded(Long sessionId) {
        if (sessionId == null) {
            return;
        }
        try {
            if (count(sessionId) > 0) {
                return;
            }
            AiChatSession session = sessionMapper.selectById(sessionId);
            if (session == null || !StringUtils.hasText(session.getMessages())) {
                return;
            }
            JSONArray legacy = JSONUtil.parseArray(session.getMessages());
            if (legacy == null || legacy.isEmpty()) {
                return;
            }
            int seq = 1;
            for (int i = 0; i < legacy.size(); i++) {
                JSONObject m = legacy.getJSONObject(i);
                String role = m.getStr("role");
                if (!StringUtils.hasText(role)) {
                    continue;
                }
                long id = insertMessage(sessionId, role, m.getStr("content"), seq++);
                JSONObject card = m.getJSONObject("drugCard");
                if (card != null) {
                    saveInteraction(sessionId, id, "drug_card", card.toString());
                }
                JSONArray options = m.getJSONArray("quickReplies");
                if (options != null) {
                    JSONObject payload = JSONUtil.createObj()
                            .set("question", m.getStr("quickReplyQuestion"))
                            .set("options", options);
                    saveInteraction(sessionId, id, "quick_reply", payload.toString());
                }
            }
            log.info("已迁移历史会话消息: session={}, count={}", sessionId, legacy.size());
        } catch (Exception e) {
            log.warn("历史会话消息迁移失败（session={}）: {}", sessionId, e.getMessage());
        }
    }

    /** 启动时批量迁移旧会话。 */
    @EventListener(ApplicationReadyEvent.class)
    public void migrateAllOnStartup() {
        try {
            List<AiChatSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
                    .isNotNull(AiChatSession::getMessages));
            for (AiChatSession s : sessions) {
                if (StringUtils.hasText(s.getMessages()) && !"[]".equals(s.getMessages().trim())) {
                    migrateLegacyIfNeeded(s.getId());
                }
            }
        } catch (Exception e) {
            log.warn("启动迁移历史会话跳过: {}", e.getMessage());
        }
    }
}
