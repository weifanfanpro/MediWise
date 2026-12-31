package com.mediwise.agent.workflow;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.transaction.annotation.Transactional;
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

    /** 会话模型消息表 Mapper。 */
    private final ConversationMessageMapper messageMapper;

    /** 消息卡片、快捷选项等 UI 交互扩展表 Mapper。 */
    private final MessageInteractionMapper interactionMapper;

    /** AI 会话表 Mapper，用于刷新会话时间并读取待迁移的旧 messages 字段。 */
    private final AiChatSessionMapper sessionMapper;

    /** Redis 工具，用于写入消息后失效会话列表缓存。 */
    private final RedisUtil redisUtil;

    /**
     * 追加一轮用户提问与 AI 回复，并可选挂载药品卡片、快捷选项等 UI 交互扩展。
     * <p>synchronized 串行分配会话内递增 seq；写入消息后刷新会话 updatedAt，
     * 并删除 Redis 中该用户的会话列表缓存 {@code ai:chat:sessions:{userId}}。</p>
     *
     * @param session       会话实体（需含 id 与 userId），本方法会同步修改其 updatedAt
     * @param userText      用户消息文本，null 时按空字符串落库
     * @param assistantText AI 回复文本，null 时按空字符串落库
     * @param drugCard      关联到 AI 回复上的药品卡片 JSON，可为 null
     * @param quickReply    关联到 AI 回复上的快捷回复 JSON（含 question/options），可为 null
     */
    @Transactional(rollbackFor = Exception.class)
    public synchronized void appendExchange(AiChatSession session,
                                            String userText,
                                            String assistantText,
                                            JSONObject drugCard,
                                            JSONObject quickReply) {
        appendExchangeInternal(session, userText, assistantText, drugCard, quickReply, "COMPLETE");
    }

    /**
     * 追加一轮带状态标记的问答（事务内写入 user + assistant + UI 扩展，任何一步失败整体回滚不留孤立用户消息）。
     *
     * @param session       当前会话实体
     * @param userText      用户消息文本
     * @param assistantText 助手回复正文
     * @param drugCard      药品卡片 JSON（可空）
     * @param quickReply    快捷回复 JSON（可空）
     * @param status        消息状态：{@code COMPLETE} 正常完成 / {@code INTERRUPTED} 流式中断 / {@code FAILED} 失败
     */
    @Transactional(rollbackFor = Exception.class)
    public synchronized void appendExchange(AiChatSession session,
                                            String userText,
                                            String assistantText,
                                            JSONObject drugCard,
                                            JSONObject quickReply,
                                            String status) {
        appendExchangeInternal(session, userText, assistantText, drugCard, quickReply, status);
    }

    /**
     * 事务内实际写入逻辑（内部直接调用避免自调用代理歧义，由上方两个公开入口开启事务）。
     *
     * @param session       会话实体
     * @param userText      用户正文
     * @param assistantText 助手正文
     * @param drugCard      药品卡片 JSON
     * @param quickReply    快捷回复 JSON
     * @param status        消息状态
     */
    private void appendExchangeInternal(AiChatSession session, String userText, String assistantText,
                                        JSONObject drugCard, JSONObject quickReply, String status) {
        Long sessionId = session.getId();
        // 写入本轮前先把用户对上一张快捷卡片的点选值回写到卡片 payload（失败不影响本轮主事务）
        recordPreviousCardSelectionQuietly(sessionId, userText);
        int seq = nextSeq(sessionId);
        insertMessage(sessionId, "user", userText, seq++, "COMPLETE");
        long assistantId = insertMessage(sessionId, "assistant", assistantText, seq,
                status == null || status.isBlank() ? "COMPLETE" : status);
        if (drugCard != null) {
            saveInteraction(sessionId, assistantId, "drug_card", drugCard.toString());
        }
        if (quickReply != null) {
            saveInteraction(sessionId, assistantId, "quick_reply", quickReply.toString());
        }
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        // 会话列表缓存包含最近活跃时间，落库后主动失效保证列表排序及时更新
        redisUtil.delete("ai:chat:sessions:" + session.getUserId());
    }

    /**
     * 在新一轮用户输入落库前，若用户输入命中了上一条助手消息卡片中的某个选项（label 或 value 相等），
     * 把选中 label 回写到该卡片交互记录的 payload JSON（key: selectedLabel），供刷新/换端后展示「已选择」。
     * <p>任何异常只吞掉记 debug 日志，不抛出到外层事务。</p>
     *
     * @param sessionId 会话 id
     * @param userText  本轮用户输入文本
     */
    private void recordPreviousCardSelectionQuietly(Long sessionId, String userText) {
        if (sessionId == null || !StringUtils.hasText(userText)) {
            return;
        }
        try {
            ConversationMessage lastAssistant = messageMapper.selectOne(
                    new LambdaQueryWrapper<ConversationMessage>()
                            .eq(ConversationMessage::getSessionId, sessionId)
                            .eq(ConversationMessage::getRole, "assistant")
                            .orderByDesc(ConversationMessage::getSeq)
                            .last("limit 1"));
            if (lastAssistant == null || lastAssistant.getId() == null) {
                return;
            }
            List<MessageInteraction> rows = interactionMapper.selectList(
                    new LambdaQueryWrapper<MessageInteraction>()
                            .eq(MessageInteraction::getSessionId, sessionId)
                            .eq(MessageInteraction::getMessageId, lastAssistant.getId())
                            .eq(MessageInteraction::getType, "quick_reply")
                            .last("limit 1"));
            if (rows == null || rows.isEmpty()) {
                return;
            }
            MessageInteraction it = rows.get(0);
            JSONObject qr = JSONUtil.parseObj(it.getPayloadJson());
            if (StringUtils.hasText(qr.getStr("selectedLabel"))) {
                return;
            }
            cn.hutool.json.JSONArray opts = qr.getJSONArray("options");
            if (opts == null || opts.isEmpty()) {
                return;
            }
            String t = userText.trim();
            for (int i = 0; i < opts.size(); i++) {
                JSONObject o = opts.getJSONObject(i);
                if (o == null) {
                    continue;
                }
                String label = o.getStr("label");
                String value = o.getStr("value");
                if ((label != null && label.equals(t)) || (value != null && value.equals(t))) {
                    qr.set("selectedLabel", StringUtils.hasText(label) ? label : value);
                    it.setPayloadJson(qr.toString());
                    interactionMapper.updateById(it);
                    return;
                }
            }
        } catch (Exception e) {
            log.debug("记录选项卡片选中状态跳过: session={}, err={}", sessionId, e.getMessage());
        }
    }

    /**
     * 删除指定会话的全部消息明细与交互扩展记录（供删除会话时同事务级联清理，保留历史不残留）。
     *
     * @param sessionId 会话 id（可空，空值忽略）
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSessionData(Long sessionId) {
        if (sessionId == null) {
            return;
        }
        interactionMapper.delete(new LambdaQueryWrapper<MessageInteraction>()
                .eq(MessageInteraction::getSessionId, sessionId));
        messageMapper.delete(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId));
    }

    /**
     * 查询会话当前最大消息序号（无消息时为 0），供协议 message_id 与业务 seq 使用同一基准。
     *
     * @param sessionId 会话 id
     * @return 最大 seq 或 0
     */
    public int maxSeq(Long sessionId) {
        ConversationMessage last = messageMapper.selectOne(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit 1"));
        return last == null || last.getSeq() == null ? 0 : last.getSeq();
    }

    /**
     * 计算会话内下一条消息的单调递增 seq。
     *
     * @param sessionId 会话 id
     * @return 当前最大 seq 加 1；无历史消息或 seq 为空时返回 1
     */
    private int nextSeq(Long sessionId) {
        ConversationMessage last = messageMapper.selectOne(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit 1"));
        return last == null || last.getSeq() == null ? 1 : last.getSeq() + 1;
    }

    /**
     * 向消息主表插入单条消息。
     *
     * @param sessionId 会话 id
     * @param role      消息角色（如 user、assistant）
     * @param content   消息正文，null 转为空字符串
     * @param seq       会话内消息序号
     * @return 插入后生成的主键消息 id
     */
    private long insertMessage(Long sessionId, String role, String content, int seq, String status) {
        ConversationMessage msg = new ConversationMessage();
        msg.setSessionId(sessionId);
        msg.setRole(role);
        msg.setContent(content == null ? "" : content);
        msg.setSeq(seq);
        msg.setStatus(status == null || status.isBlank() ? "COMPLETE" : status);
        msg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(msg);
        return msg.getId();
    }

    /**
     * 向交互扩展表保存一条挂载在消息上的 UI 扩展。
     *
     * @param sessionId   会话 id
     * @param messageId   关联的消息主键 id
     * @param type        扩展类型（drug_card 或 quick_reply）
     * @param payloadJson 扩展内容 JSON 字符串
     */
    private void saveInteraction(Long sessionId, Long messageId, String type, String payloadJson) {
        MessageInteraction it = new MessageInteraction();
        it.setSessionId(sessionId);
        it.setMessageId(messageId);
        it.setType(type);
        it.setPayloadJson(payloadJson);
        it.setCreatedAt(LocalDateTime.now());
        interactionMapper.insert(it);
    }

    /**
     * 分页读取会话消息（从最新往前偏移取页，页内按 seq 正序），组装为 App 原协议 JSON。
     * <p>读取前先触发一次旧会话按需迁移；limit 限制在 1~50 之间。</p>
     *
     * @param sessionId 会话 id
     * @param offset    从最新记录往前的偏移条数，负值按 0 处理
     * @param limit     单页条数，自动收敛到 1~50
     * @return JSON 数组，每项含 role/content，并合并 drugCard 或 quickReplyQuestion/quickReplies
     */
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

    /**
     * 统计会话在消息主表中的消息条数。
     *
     * @param sessionId 会话 id
     * @return 消息总条数
     */
    public int count(Long sessionId) {
        return Math.toIntExact(messageMapper.selectCount(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)));
    }

    /**
     * 读取给模型用的最近历史消息，仅保留 role 与 content，按 seq 正序排列。
     * <p>读取前先触发一次旧会话按需迁移。</p>
     *
     * @param sessionId 会话 id
     * @param limit     最近消息条数，小于 1 时按 1 处理
     * @return 仅含 role/content 字段的 JSON 数组
     */
    public JSONArray modelHistory(Long sessionId, int limit) {
        migrateLegacyIfNeeded(sessionId);
        List<ConversationMessage> rows = messageMapper.selectList(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .orderByDesc(ConversationMessage::getSeq)
                .last("limit " + Math.max(1, limit)));
        rows.sort(Comparator.comparing(ConversationMessage::getSeq));
        // 批量查出本轮历史消息的选项卡片负载，把卡片问题与选项并入模型可见上下文（UI 气泡正文不受影响，不重复展示）
        Map<Long, JSONObject> cardByMessage = new HashMap<>();
        if (!rows.isEmpty()) {
            try {
                List<Long> ids = rows.stream().map(ConversationMessage::getId).filter(java.util.Objects::nonNull).toList();
                if (!ids.isEmpty()) {
                    List<MessageInteraction> cards = interactionMapper.selectList(
                            new LambdaQueryWrapper<MessageInteraction>()
                                    .eq(MessageInteraction::getSessionId, sessionId)
                                    .in(MessageInteraction::getMessageId, ids)
                                    .eq(MessageInteraction::getType, "quick_reply"));
                    for (MessageInteraction c : cards) {
                        if (c.getMessageId() != null && c.getPayloadJson() != null) {
                            cardByMessage.putIfAbsent(c.getMessageId(), JSONUtil.parseObj(c.getPayloadJson()));
                        }
                    }
                }
            } catch (Exception ignore) {
                // 交互扩展读取失败时降级为仅正文历史，不阻断对话
            }
        }
        JSONArray arr = JSONUtil.createArray();
        for (ConversationMessage row : rows) {
            String content = row.getContent();
            if ("assistant".equals(row.getRole()) && "INTERRUPTED".equals(row.getStatus()) && content != null) {
                content = content + "\n（注：这条回复当时被中断，未完整生成）";
            }
            if ("assistant".equals(row.getRole()) && cardByMessage.containsKey(row.getId())) {
                JSONObject qr = cardByMessage.get(row.getId());
                String q = qr.getStr("question", "");
                StringBuilder cardNote = new StringBuilder("[系统选项卡片");
                if (StringUtils.hasText(q)) {
                    cardNote.append("提问：").append(q.length() > 120 ? q.substring(0, 120) : q);
                }
                cn.hutool.json.JSONArray opts = qr.getJSONArray("options");
                if (opts != null && !opts.isEmpty()) {
                    List<String> labels = new ArrayList<>();
                    for (int i = 0; i < opts.size() && labels.size() < 8; i++) {
                        JSONObject o = opts.getJSONObject(i);
                        if (o != null) {
                            String l = o.getStr("label", o.getStr("value"));
                            if (StringUtils.hasText(l)) {
                                labels.add(l);
                            }
                        }
                    }
                    if (!labels.isEmpty()) {
                        String joined = String.join(" / ", labels);
                        cardNote.append("；选项：").append(joined.length() > 200 ? joined.substring(0, 200) : joined);
                    }
                }
                String selected = qr.getStr("selectedLabel");
                if (StringUtils.hasText(selected)) {
                    cardNote.append("；用户已点选：").append(selected);
                }
                cardNote.append(']');
                content = (content == null ? "" : content) + "\n" + cardNote;
            }
            arr.put(JSONUtil.createObj().set("role", row.getRole()).set("content", content));
        }
        return arr;
    }

    /**
     * 将消息实体列表转换为 App 原协议 JSON 数组，并批量合并其 UI 交互扩展。
     *
     * @param sessionId 会话 id
     * @param rows      已按展示顺序排好的消息列表
     * @return 合并 drugCard / quickReply 信息后的 JSON 数组；rows 为空时返回空数组
     */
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
            String status = row.getStatus() == null ? "COMPLETE" : row.getStatus();
            JSONObject json = JSONUtil.createObj().set("role", row.getRole()).set("content", row.getContent())
                    .set("status", status).set("isError", "FAILED".equals(status));
            for (MessageInteraction it : byMessage.getOrDefault(row.getId(), List.of())) {
                if ("drug_card".equals(it.getType())) {
                    json.set("drugCard", JSONUtil.parseObj(it.getPayloadJson()));
                } else if ("quick_reply".equals(it.getType())) {
                    JSONObject qr = JSONUtil.parseObj(it.getPayloadJson());
                    json.set("quickReplyQuestion", qr.getStr("question"));
                    json.set("quickReplies", qr.getJSONArray("options"));
                    if (StringUtils.hasText(qr.getStr("selectedLabel"))) {
                        json.set("selectedReplyLabel", qr.getStr("selectedLabel"));
                    }
                }
            }
            result.put(json);
        }
        return result;
    }

    /**
     * 旧会话按需迁移：session.messages 有值且消息主表为空时，解析并写入消息主表与交互扩展表。
     * <p>synchronized 防止并发重复迁移；迁移异常仅记录 warn 日志并吞掉，不影响正常读消息流程。</p>
     *
     * @param sessionId 会话 id，为 null 时直接返回
     */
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
                // 缺少角色的脏数据跳过，避免写入无法使用的模型消息
                if (!StringUtils.hasText(role)) {
                    continue;
                }
                long id = insertMessage(sessionId, role, m.getStr("content"), seq++, "COMPLETE");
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

    /**
     * 应用启动完成后批量迁移旧会话消息。
     * <p>由 ApplicationReadyEvent 触发，扫描 messages 非空且非 {@code "[]"} 的会话逐个迁移；
     * 整体异常仅记录 warn 日志，不阻断应用启动。</p>
     */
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
