package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * AI 顾问发送消息（可选深度思考、联网搜索与关联咨询药品）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AiChatSendRequest {
    private Long sessionId;
    @NotBlank(message = ExceptionMessageConstants.CHAT_MESSAGE_REQUIRED)
    private String message;
    private Boolean deepThinking;
    private Boolean webSearch;
    private Long consultMedicineId;
    /** 从药品卡片进入时携带的平台药品库 id（如点击卡片「设置用药提醒」） */
    private Long libraryId;
    /**
     * 是否走依尼知识库 RAG；null/true 表示开启（RAG 未就绪时自动回退）。
     * 提醒合理性检查等结构化任务应显式置 false，避免检索噪声干扰 JSON 输出。
     */
    private Boolean useKnowledgeBase;
}
