package com.mediwise.agent.workflow.handler;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.mediwise.agent.workflow.ChatWorkflowDispatcher;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.AiProperties;
import com.mediwise.dto.request.AiChatSendRequest;
import com.mediwise.entity.AiChatSession;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.AiChatSessionMapper;
import com.mediwise.mapper.MedicineLibraryMapper;
import dev.langchain4j.data.segment.TextSegment;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 板块处理器公共能力：SSE 固定回复、quick_reply、会话持久化、药品卡片组装。
 *
 * @author mediwise
 * @date 2026/12/18
 */
@Component
@RequiredArgsConstructor
public class WorkflowHandlerSupport {

    private final WorkflowProperties workflowProperties;
    private final AiProperties aiProperties;
    private final RedisUtil redisUtil;
    private final AiChatSessionMapper sessionMapper;
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    private final MedicineLibraryMapper medicineLibraryMapper;

    public record Option(String label, String value) {
    }

    public void sendQuickReply(ChatWorkflowDispatcher.WorkflowEmitter emitter,
                               AtomicBoolean cancelled,
                               String question,
                               List<Option> options,
                               Runnable onFailure) {
        try {
            if (cancelled.get()) {
                return;
            }
            sendEvent(emitter, cancelled, "quick_reply", quickReplyPayload(question, options).toString());
        } catch (Exception e) {
            if (onFailure != null) {
                onFailure.run();
            }
            org.slf4j.LoggerFactory.getLogger(WorkflowHandlerSupport.class)
                    .warn("quick_reply 下发失败: {}", e.getMessage());
        }
    }

    public JSONObject quickReplyPayload(String question, List<Option> options) {
        JSONArray arr = JSONUtil.createArray();
        for (Option o : options) {
            arr.put(JSONUtil.createObj().set("label", o.label()).set("value", o.value()));
        }
        return JSONUtil.createObj().set("question", question).set("options", arr);
    }

    /** 以 DeepSeek 协议格式下发一段固定文本并收尾，同时持久化问答和限流。 */
    public void sendFixedReply(String userId,
                               AiChatSession session,
                               AiChatSendRequest request,
                               ChatWorkflowDispatcher.WorkflowEmitter emitter,
                               AtomicBoolean cancelled,
                               int reqMsgId,
                               int respMsgId,
                               String text,
                               String rateKey,
                               String rateCountBefore,
                               Runnable beforeFinish) {
        sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                text, rateKey, rateCountBefore, beforeFinish, null);
    }

    public void sendFixedReply(String userId,
                               AiChatSession session,
                               AiChatSendRequest request,
                               ChatWorkflowDispatcher.WorkflowEmitter emitter,
                               AtomicBoolean cancelled,
                               int reqMsgId,
                               int respMsgId,
                               String text,
                               String rateKey,
                               String rateCountBefore,
                               Runnable beforeFinish,
                               JSONObject quickReply) {
        try {
            sendEvent(emitter, cancelled, "ready", JSONUtil.createObj()
                    .set("session_id", session.getId())
                    .set("request_message_id", reqMsgId)
                    .set("response_message_id", respMsgId)
                    .set("model_type", "default")
                    .toString());

            JSONObject frag = JSONUtil.createObj()
                    .set("id", 1)
                    .set("type", "RESPONSE")
                    .set("content", text)
                    .set("references", JSONUtil.createArray())
                    .set("stage_id", 1);
            JSONObject responseObj = JSONUtil.createObj()
                    .set("message_id", respMsgId)
                    .set("parent_id", reqMsgId)
                    .set("model", aiProperties.getDeepseekModel())
                    .set("role", "ASSISTANT")
                    .set("thinking_enabled", false)
                    .set("status", "FINISHED")
                    .set("accumulated_token_usage", 0)
                    .set("inserted_at", System.currentTimeMillis() / 1000.0)
                    .set("search_enabled", false)
                    .set("fragments", JSONUtil.createArray().put(frag))
                    .set("conversation_mode", "DEFAULT");
            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("v", JSONUtil.createObj().set("response", responseObj))
                    .toString());

            if (beforeFinish != null) {
                beforeFinish.run();
            }

            double endSec = System.currentTimeMillis() / 1000.0;
            sendData(emitter, cancelled, JSONUtil.createObj()
                    .set("p", "response")
                    .set("o", "BATCH")
                    .set("v", JSONUtil.createArray()
                            .put(JSONUtil.createObj().set("p", "quasi_status").set("v", "FINISHED")))
                    .toString());
            sendEvent(emitter, cancelled, "update_chat_status", JSONUtil.createObj()
                    .set("generated_at", endSec)
                    .set("mute", JSONUtil.createObj())
                    .set("quotas", JSONUtil.createArray())
                    .toString());
            sendEvent(emitter, cancelled, "update_session", JSONUtil.createObj()
                    .set("updated_at", endSec)
                    .toString());
            sendEvent(emitter, cancelled, "title", JSONUtil.createObj()
                    .set("content", session.getTitle())
                    .toString());
            sendEvent(emitter, cancelled, "close", JSONUtil.createObj()
                    .set("click_behavior", "none")
                    .set("auto_resume", false)
                    .toString());
            emitter.complete();
        } catch (Exception e) {
            if (!cancelled.get()) {
                org.slf4j.LoggerFactory.getLogger(WorkflowHandlerSupport.class)
                        .warn("固定回复下发失败: {}", e.getMessage());
            }
        }

        persistExchange(session, request.getMessage(), text, quickReply);
        redisUtil.increment(rateKey);
        if (rateCountBefore == null) {
            redisUtil.expire(rateKey, 1, TimeUnit.MINUTES);
        }
    }

    /** 通过双表消息服务保存本轮问答及 UI 扩展。 */
    public void persistExchange(AiChatSession session, String userText, String assistantText, JSONObject quickReply) {
        conversationMessageService.appendExchange(session, userText, assistantText, null, quickReply);
    }

    /** 按 MySQL 最新药品记录组装药品小卡片事件（MySQL 优先链路）。 */
    public JSONObject buildDrugCard(MedicineLibrary row) {
        String trade = row.getTradeName() == null ? "" : row.getTradeName().trim();
        String generic = row.getGenericName() == null ? "" : row.getGenericName().trim();
        String body = libraryCardBody(row);
        String summary = body.length() > 150 ? body.substring(0, 150) + "…" : body;
        String detail = body.length() > 600 ? body.substring(0, 600) + "…" : body;
        JSONObject card = JSONUtil.createObj()
                .set("name", StringUtils.hasText(trade) ? trade : (StringUtils.hasText(generic) ? generic : "药品信息"))
                .set("tradeName", trade)
                .set("genericName", generic)
                .set("section", "")
                .set("summary", summary)
                .set("detail", detail);
        if (row.getId() != null) {
            card.set("libraryId", String.valueOf(row.getId()));
        }
        if (StringUtils.hasText(row.getImageUrl())) {
            card.set("imageUrl", row.getImageUrl());
        }
        return JSONUtil.createObj().set("card", card);
    }

    /** 按向量检索命中的 TextSegment 组装药品小卡片（非结构化兜底链路）。 */
    public JSONObject buildDrugCard(TextSegment segment, Double score) {
        Map<String, Object> meta = segment != null && segment.metadata() != null ? segment.metadata().toMap() : Map.of();
        String drug = str(meta.get("drug_name"));
        String trade = str(meta.get("trade_name"));
        String generic = str(meta.get("generic_name"));
        String section = str(meta.get("section"));
        String text = segment != null && segment.text() != null ? segment.text().trim() : "";
        String summary = text.length() > 150 ? text.substring(0, 150) + "…" : text;
        String detail = text.length() > 600 ? text.substring(0, 600) + "…" : text;
        JSONObject card = JSONUtil.createObj()
                .set("name", StringUtils.hasText(drug) ? drug : (StringUtils.hasText(trade) ? trade : "药品信息"))
                .set("tradeName", trade)
                .set("genericName", generic)
                .set("section", section)
                .set("summary", summary)
                .set("detail", detail);
        if (score != null) {
            card.set("score", Math.round(score * 1000) / 1000.0);
        }
        if (StringUtils.hasText(str(meta.get("library_id")))) {
            card.set("libraryId", str(meta.get("library_id")));
        }
        if (StringUtils.hasText(str(meta.get("doc_id")))) {
            card.set("docId", meta.get("doc_id"));
        }
        String imageUrl = resolveDrugImageUrl(meta);
        if (StringUtils.hasText(imageUrl)) {
            card.set("imageUrl", imageUrl);
        }
        return JSONUtil.createObj().set("card", card);
    }

    private static String libraryCardBody(MedicineLibrary row) {
        StringBuilder sb = new StringBuilder();
        appendLine(sb, "适应症", row.getIndication());
        appendLine(sb, "用法用量", row.getDosageSummary());
        appendLine(sb, "单次用量", row.getDoseText());
        if (row.getDailyFrequency() != null) {
            appendLine(sb, "每日次数", row.getDailyFrequency() + " 次");
        }
        appendLine(sb, "注意事项", row.getWarnings());
        appendLine(sb, "禁忌", row.getContraindications());
        return sb.toString();
    }

    private static void appendLine(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append('\n');
        }
        sb.append('【').append(label).append('】').append(value.trim());
    }

    /** 按 library_id（兜底按商品名）查药品库图片地址，供 App 卡片展示。 */
    private String resolveDrugImageUrl(Map<String, Object> meta) {
        try {
            MedicineLibrary row = null;
            String libraryId = str(meta.get("library_id"));
            if (StringUtils.hasText(libraryId)) {
                row = medicineLibraryMapper.selectById(Long.valueOf(libraryId));
            }
            if (row == null) {
                String trade = str(meta.get("trade_name"));
                String drug = str(meta.get("drug_name"));
                String name = StringUtils.hasText(trade) ? trade : drug;
                if (StringUtils.hasText(name)) {
                    row = medicineLibraryMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MedicineLibrary>()
                            .eq(MedicineLibrary::getTradeName, name)
                            .last("limit 1"));
                }
            }
            return row == null ? null : row.getImageUrl();
        } catch (Exception e) {
            return null;
        }
    }

    public static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private void sendEvent(ChatWorkflowDispatcher.WorkflowEmitter emitter,
                           AtomicBoolean cancelled,
                           String name,
                           String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.sendEvent(name, json);
    }

    private void sendData(ChatWorkflowDispatcher.WorkflowEmitter emitter,
                          AtomicBoolean cancelled,
                          String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.sendData(json);
    }

    public int stateTtlMinutes() {
        return workflowProperties.getGuideStateTtlMinutes();
    }
}
