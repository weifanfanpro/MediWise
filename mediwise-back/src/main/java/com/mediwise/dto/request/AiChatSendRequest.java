package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * AI 顾问发送消息请求（可选深度思考、联网搜索与关联咨询药品）。
 * <p>当前对话主链路为 SSE 流式接口 {@code /send-stream}，字段校验失败返回业务码 2001。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AiChatSendRequest {
    /** 会话 ID（ai_chat_sessions.id）；为 null 时服务端新建会话，非空时须属于当前用户 */
    private Long sessionId;

    /** 用户消息正文；必填（{@code @NotBlank}），不允许为空白文本 */
    @NotBlank(message = ExceptionMessageConstants.CHAT_MESSAGE_REQUIRED)
    private String message;

    /** 是否开启深度思考；可空，仅 true 开启，null/false 均关闭 */
    private Boolean deepThinking;

    /** 是否开启联网搜索；可空，仅 true 开启，null/false 均关闭 */
    private Boolean webSearch;

    /** 关联咨询药品的档案 ID（medicines.id），用于把指定药品资料带入对话上下文；可空 */
    private Long consultMedicineId;

    /** 从药品卡片进入时携带的平台药品库 ID（medicine_library.id，如点击卡片「设置用药提醒」）；可空 */
    private Long libraryId;

    /** 快捷按钮对应的确定性动作标识（如 REMINDER_CONFIRM 或 DRUG_CONSULT）；非空时跳过意图模型直走快路径；可空 */
    private String actionId;

    /** 按钮携带的完整语义文本（用于消除短标签歧义），仅配合 actionId 或澄清候选使用；可空 */
    private String actionQuery;

    /**
     * 是否走依尼知识库 RAG；null/true 表示开启（RAG 未就绪时自动回退）。
     * 提醒合理性检查等结构化任务应显式置 false，避免检索噪声干扰 JSON 输出。
     */
    private Boolean useKnowledgeBase;
}
