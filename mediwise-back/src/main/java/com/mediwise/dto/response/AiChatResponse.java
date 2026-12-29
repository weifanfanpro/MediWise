package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * AI 用药顾问单轮回复 / 提醒合理性评估结果：回复正文、深度思考与用药建议摘要。
 * <p>当前主要用于 {@code /check-reminder} 与 {@code /check-reminder-plan} 提醒合理性评估接口；
 * 普通 AI 对话走 SSE 流式接口，不使用本类承载。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class AiChatResponse {
    /** 会话 ID（预留字段；当前提醒检查接口未赋值，为 null） */
    private Long sessionId;

    /** 会话标题（预留字段；当前提醒检查接口未赋值，为 null） */
    private String title;

    /** AI 生成的完整分析正文（提醒检查场景下包含详细分析与末尾 JSON 建议块） */
    private String content;

    /** 模型深度思考过程文本；未开启深度思考或模型未返回 reasoning_content 时为 null */
    private String reasoning;

    /** 本轮是否开启深度思考 */
    private Boolean deepThinking;

    /** 本轮是否使用了知识库 RAG system prompt（预留字段，当前提醒检查构建路径未赋值，为 null）。 */
    private Boolean knowledgeUsed;

    /** 知识库命中条数（未使用知识库或未赋值时为 null）。 */
    private Integer knowledgeHitCount;

    /** 从正文 JSON 块解析出的结构化用药建议；正文无匹配 JSON 或解析失败时为 null */
    private Suggestion suggestion;

    /**
     * AI 输出的结构化用药建议：由模型正文末尾的 JSON 块解析而来，字段值以模型输出为准，均可为 null。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    @Builder
    public static class Suggestion {
        /** 当前提醒方案是否合理（true 合理 / false 不合理 / null 模型未给出） */
        private Boolean reasonable;

        /** 一句话结论摘要 */
        private String summary;

        /** 建议每日服药次数，单位：次/日 */
        private Integer suggestedDailyFrequency;

        /** 建议服药时刻列表（元素格式 {@code HH:mm}）；模型未给出时为 null */
        private java.util.List<String> suggestedTimes;

        /** 建议单次剂量文本（如「每次 1 片」） */
        private String suggestedDoseText;

        /** 建议餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹 */
        private String suggestedMealTiming;

        /** 补充注意事项或风险提示说明 */
        private String notes;
    }
}
