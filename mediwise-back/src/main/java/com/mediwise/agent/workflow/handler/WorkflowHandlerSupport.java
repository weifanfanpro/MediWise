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

    /** 工作流配置，提供引导状态有效期等参数 */
    private final WorkflowProperties workflowProperties;
    /** AI 模型配置，固定回复协议中的 model 字段取 DeepSeek 模型名 */
    private final AiProperties aiProperties;
    /** Redis 工具（保留注入以兼容既有构造签名；固定模板回复不消耗模型配额，模型配额统一由 AiChatServiceImpl 计） */
    private final RedisUtil redisUtil;
    /** 会话 Mapper（当前类保留注入，消息落库由会话消息服务统一完成） */
    private final AiChatSessionMapper sessionMapper;
    /** 会话消息服务，负责将一问一答及 UI 扩展双表落库 */
    private final com.mediwise.agent.workflow.ConversationMessageService conversationMessageService;
    /** 药品库 Mapper，用于按主键或商品名查询药品图片 */
    private final MedicineLibraryMapper medicineLibraryMapper;

    /**
     * 快捷回复选项。
     *
     * @param label    展示给用户的选项文案
     * @param value    用户点选后回传的值
     * @param actionId 可选的确定性动作标识；旧版客户端忽略该字段并回传 {@code value}，新版客户端可回传该字段
     * @author mediwise
     * @date 2026/12/29
     */
    public record Option(String label, String value, String actionId) {

        /**
         * 创建不携带动作标识的普通选项（保持原调用方式兼容）。
         *
         * @param label 展示给用户的选项文案
         * @param value 用户点选后回传的值
         */
        public Option(String label, String value) {
            this(label, value, null);
        }
    }

    /**
     * 发送 {@code quick_reply} 命名事件；若发送异常则执行失败回调（通常用于清理待确认状态）并记录告警。
     * <p>发送的固定模板内容不产生模型 token 消耗，配额只统计主对话模型实际输出。</p>
     *
     * @param emitter    SSE 输出通道
     * @param cancelled  取消标记；已取消时直接跳过发送
     * @param question   选项上方展示的问题文案
     * @param options    可点选选项列表
     * @param onFailure  发送失败后的补偿动作；可为 null
     */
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

    /**
     * 构建快捷回复协议负载，包含 question 与由 label/value 组成的 options 数组。
     *
     * @param question 问题文案
     * @param options  选项列表
     * @return 可直接序列化或随会话落库的 JSON 对象
     */
    public JSONObject quickReplyPayload(String question, List<Option> options) {
        JSONArray arr = JSONUtil.createArray();
        for (Option o : options) {
            JSONObject item = JSONUtil.createObj().set("label", o.label()).set("value", o.value());
            if (StringUtils.hasText(o.actionId())) {
                item.set("actionId", o.actionId());
            }
            arr.put(item);
        }
        return JSONUtil.createObj().set("question", question).set("options", arr);
    }

    /**
     * 以 DeepSeek 兼容协议下发一段固定文本并收尾，同时持久化问答（固定模板回复不消耗模型配额）。
     *
     * @param userId          用户 ID（当前方法保留参数，落库归属由 session 决定）
     * @param session         当前会话
     * @param request         当前用户请求
     * @param emitter         SSE 输出通道
     * @param cancelled       取消标记；已取消时跳过各帧发送，但仍会执行收尾持久化
     * @param reqMsgId        用户请求消息 ID
     * @param respMsgId       助手回复消息 ID
     * @param text            固定回复正文
     * @param rateKey         兼容保留的限流键参数（本方法不递增配额）
     * @param rateCountBefore 兼容保留的计数快照参数（本方法不使用）
     * @param beforeFinish    在 close 事件前执行的附加动作（如发送快捷回复）；可为 null
     */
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
                text, rateKey, rateCountBefore, beforeFinish, null, null);
    }

    /**
     * 下发固定回复及可选持久化快捷回复负载，按 ready、响应片段、状态完成、会话更新、标题、close 顺序输出 SSE。
     * <p>发送阶段异常仅记录日志并中断后续 SSE 帧，随后仍尝试持久化问答（不计模型配额）。</p>
     *
     * @param userId          用户 ID（当前方法保留参数，落库归属由 session 决定）
     * @param session         当前会话
     * @param request         当前用户请求，落库时取其原始 message
     * @param emitter         SSE 输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        用户请求消息 ID
     * @param respMsgId       助手回复消息 ID
     * @param text            固定回复正文
     * @param rateKey         兼容保留的限流键参数（本方法不递增配额）
     * @param rateCountBefore 兼容保留的计数快照参数（本方法不使用）
     * @param beforeFinish    在 quasi_status 完成前执行的回调；可为 null
     * @param quickReply      随助手消息持久化的 UI 快捷回复负载；可为 null，本方法不直接发送该对象
     */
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
        sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId,
                text, rateKey, rateCountBefore, beforeFinish, quickReply, null);
    }

    /**
     * 完整参数的固定回复下发：同时支持指定持久化的药品卡片 JSON。
     *
     * @param userId          用户 ID
     * @param session         当前会话
     * @param request         当前用户请求
     * @param emitter         SSE 输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        用户请求消息 ID
     * @param respMsgId       助手回复消息 ID
     * @param text            固定回复正文
     * @param rateKey         兼容保留的限流键参数（本方法不递增配额）
     * @param rateCountBefore 兼容保留的计数快照参数（本方法不使用）
     * @param beforeFinish    在 quasi_status 完成前执行的回调；可为 null
     * @param quickReply      随助手消息持久化的 UI 快捷回复负载；可为 null
     * @param drugCard        随助手消息持久化的药品卡片 JSON（内层 card 对象）；可为 null
     */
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
                               JSONObject quickReply,
                               JSONObject drugCard) {
        try {
            // ready 事件建立请求与响应消息 ID 的关联
            sendEvent(emitter, cancelled, "ready", JSONUtil.createObj()
                    .set("session_id", session.getId())
                    .set("request_message_id", reqMsgId)
                    .set("response_message_id", respMsgId)
                    .set("model_type", "default")
                    .toString());

            // 构造 DeepSeek 风格的单片段 ASSISTANT 响应，模型名取配置值且关闭思考与联网标识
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

        // 持久化本轮固定模板问答；固定卡片/追问未消耗模型 token，不再扣减用户模型对话配额（配额只在主模型产出正文时计）。
        // SSE 已 close/complete，落库异常必须就地吞掉记日志，绝不能外抛触发上层误判 handler 失败并重跑主模型流。
        try {
            persistExchange(session, request.getMessage(), text, drugCard, quickReply);
        } catch (Exception persistEx) {
            org.slf4j.LoggerFactory.getLogger(WorkflowHandlerSupport.class)
                    .warn("固定回复落库失败（SSE 已完成，不再重跑主链路）: session={}, err={}",
                            session.getId(), persistEx.getMessage());
        }
    }

    /**
     * 下发带药品卡片与可选快捷按钮的固定模板回复：数值逐字取自结构化字段不经模型改写，并把卡片一并持久化。
     * <p>发送顺序为先 ready、药品卡片命名事件、正文数据帧，再执行收尾与持久化，保证前端气泡已就绪且刷新后卡片仍在。</p>
     *
     * @param userId          用户 ID
     * @param session         当前会话
     * @param request         当前用户请求（取原始 message 落库）
     * @param emitter         SSE 输出通道
     * @param cancelled       取消标记
     * @param reqMsgId        用户请求消息 ID
     * @param respMsgId       助手回复消息 ID
     * @param text            固定回复正文
     * @param drugCard        内层药品卡片 JSON（{@code card} 字段对应的值），写入 message_interactions；可空
     * @param drugCardEvent   完整的 {@code {"card":...}} 事件负载，用于实时下发命名事件 drug_card；可空
     * @param options         追问快捷选项列表（可空）
     * @param quickQuestion   追问快捷选项上方说明（可空）
     * @param rateKey         兼容保留的限流键参数（本方法不递增配额）
     * @param rateCountBefore 兼容保留的计数快照参数（本方法不使用）
     */
    public void sendFixedDrugReply(String userId,
                                   AiChatSession session,
                                   AiChatSendRequest request,
                                   ChatWorkflowDispatcher.WorkflowEmitter emitter,
                                   AtomicBoolean cancelled,
                                   int reqMsgId,
                                   int respMsgId,
                                   String text,
                                   JSONObject drugCard,
                                   JSONObject drugCardEvent,
                                   List<Option> options,
                                   String quickQuestion,
                                   String rateKey,
                                   String rateCountBefore) {
        JSONObject qrPayload = (options != null && !options.isEmpty())
                ? quickReplyPayload(quickQuestion, options) : null;
        Runnable beforeFinish = () -> {
            if (drugCardEvent != null) {
                try {
                    emitter.sendEvent("drug_card", drugCardEvent.toString());
                } catch (Exception ignore) {
                    // 卡片实时发送失败不阻断正文下发，落库仍会保存卡片供刷新展示
                }
            }
            if (options != null && !options.isEmpty()) {
                sendQuickReply(emitter, cancelled, quickQuestion, options, null);
            }
        };
        sendFixedReply(userId, session, request, emitter, cancelled, reqMsgId, respMsgId, text,
                rateKey, rateCountBefore, beforeFinish, qrPayload, drugCard);
    }

    /**
     * 通过双表消息服务保存本轮用户提问、助手回答及快捷回复 UI 扩展（不带药品卡片）。
     *
     * @param session       当前会话
     * @param userText      用户原始消息
     * @param assistantText 助手回复正文
     * @param quickReply    快捷回复负载；可为 null
     */
    public void persistExchange(AiChatSession session, String userText, String assistantText, JSONObject quickReply) {
        conversationMessageService.appendExchange(session, userText, assistantText, null, quickReply);
    }

    /**
     * 通过双表消息服务保存本轮用户提问、助手回答、药品卡片及快捷回复 UI 扩展。
     *
     * @param session       当前会话
     * @param userText      用户原始消息
     * @param assistantText 助手回复正文
     * @param drugCard      药品卡片 JSON（内层 card 对象）；可为 null
     * @param quickReply    快捷回复负载；可为 null
     */
    public void persistExchange(AiChatSession session, String userText, String assistantText,
                                JSONObject drugCard, JSONObject quickReply) {
        conversationMessageService.appendExchange(session, userText, assistantText, drugCard, quickReply);
    }

    /**
     * 按 MySQL 最新药品记录组装药品小卡片负载（外层含 {@code card} 字段）。
     * 卡片标题优先取商品名，其次通用名；摘要最长 150 字、详情最长 600 字，超出部分截断并加省略号。
     *
     * @param row 药品库记录
     * @return 包含 {@code card} 对象的 JSON 事件负载
     */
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

    /**
     * 按向量检索命中的 {@link TextSegment} 组装药品小卡片（非结构化兜底链路）。
     * 摘要与详情同样限制为 150/600 字；分数四舍五入到 3 位小数，图片地址再回查 MySQL 补充。
     *
     * @param segment 命中的文本片段及其 metadata；为 null 时各元数据按空值处理
     * @param score   检索相似度分数；为 null 时不输出 score 字段
     * @return 包含 {@code card} 对象的 JSON 事件负载
     */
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

    /**
     * 拼接药品库卡片正文，按适应症、用法用量、单次用量、每日次数、注意事项、禁忌顺序输出非空字段。
     *
     * @param row 药品库记录
     * @return 多行标签文本；无有效字段时为空串
     */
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

    /**
     * 向卡片正文追加一行【标签】值；空值跳过，行间使用换行符分隔。
     *
     * @param sb    目标文本构建器
     * @param label 字段标签
     * @param value 字段值；为 null 或空白时忽略
     */
    private static void appendLine(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append('\n');
        }
        sb.append('【').append(label).append('】').append(value.trim());
    }

    /**
     * 按 metadata 中的 {@code library_id} 查药品图片，未命中再按商品名（缺省取药名）查第一条商品名匹配记录。
     * 查询异常时静默返回 null，保证卡片下发不被图片补全失败阻断。
     *
     * @param meta 向量片段元数据
     * @return 药品图片 URL；未找到或查询失败时返回 null
     */
    private String resolveDrugImageUrl(Map<String, Object> meta) {
        try {
            MedicineLibrary row = null;
            String libraryId = str(meta.get("library_id"));
            if (StringUtils.hasText(libraryId)) {
                row = medicineLibraryMapper.selectById(Long.valueOf(libraryId));
            }
            if (row == null) {
                // library_id 缺失或未命中时，按商品名兜底查询图片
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

    /**
     * 将任意对象安全转为字符串；null 转为空串。
     *
     * @param o 原始对象
     * @return 非 null 字符串
     */
    public static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    /**
     * 在未取消时发送命名 SSE 事件。
     *
     * @param emitter   SSE 输出通道
     * @param cancelled 取消标记
     * @param name      事件名
     * @param json      JSON 字符串负载
     * @throws Exception 底层 SSE 发送失败时抛出
     */
    private void sendEvent(ChatWorkflowDispatcher.WorkflowEmitter emitter,
                           AtomicBoolean cancelled,
                           String name,
                           String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.sendEvent(name, json);
    }

    /**
     * 在未取消时发送 SSE data 帧。
     *
     * @param emitter   SSE 输出通道
     * @param cancelled 取消标记
     * @param json      JSON 字符串负载
     * @throws Exception 底层 SSE 发送失败时抛出
     */
    private void sendData(ChatWorkflowDispatcher.WorkflowEmitter emitter,
                          AtomicBoolean cancelled,
                          String json) throws Exception {
        if (cancelled.get()) {
            return;
        }
        emitter.sendData(json);
    }

    /**
     * 获取引导类工作流状态的 Redis 过期时间。
     *
     * @return 状态有效期（分钟）
     */
    public int stateTtlMinutes() {
        return workflowProperties.getGuideStateTtlMinutes();
    }
}
