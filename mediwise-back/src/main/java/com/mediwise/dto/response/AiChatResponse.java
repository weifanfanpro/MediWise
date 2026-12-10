package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * AI 用药顾问单轮回复：会话信息、正文、深度思考与用药建议摘要。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class AiChatResponse {
    private Long sessionId;
    private String title;
    private String content;
    private String reasoning;
    private Boolean deepThinking;
    /** 本轮是否使用了知识库 RAG system prompt。 */
    private Boolean knowledgeUsed;
    /** 知识库命中条数（未使用知识库时为 null）。 */
    private Integer knowledgeHitCount;
    private Suggestion suggestion;

    @Data
    @Builder
    public static class Suggestion {
        private Boolean reasonable;
        private String summary;
        private Integer suggestedDailyFrequency;
        private java.util.List<String> suggestedTimes;
        private String suggestedDoseText;
        private String suggestedMealTiming;
        private String notes;
    }
}
