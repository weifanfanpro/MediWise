package com.mediwise.dto.request;

import lombok.Data;

import java.util.List;

/**
 * 请 AI 评估提醒计划是否合理（可开关思考与联网）。
 * <p>plan 为空时服务端抛出业务异常（业务码 3001）；嵌套字段未加 Bean Validation，
 * 缺失时在提示词中以默认值兜底。返回 {@code AiChatResponse} 含分析正文与解析后的结构化建议。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CheckReminderPlanRequest {
    /** 是否开启深度思考；可空，仅 true 开启，null/false 关闭 */
    private Boolean enableThinking;

    /** 是否开启联网搜索；可空，仅 true 开启，null/false 关闭 */
    private Boolean enableSearch;

    /** 待评估的提醒计划详情；必填业务参数，为 null 时服务端抛 PLAN_INFO_EMPTY 业务异常 */
    private PlanInfo plan;

    /**
     * 提醒计划评估输入信息：组装进评估提示词的药品与服药安排。
     * 各文本字段均可为 null，缺失时提示词使用「未命名药品」「其他」「未设置」等兜底文案。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    public static class PlanInfo {
        /** 药品名称；可空，null 时提示词写「未命名药品」 */
        private String drugName;

        /** 用药方式中文展示标签（如「口服」，非字典码）；可空，null 时提示词写「其他」 */
        private String usageMethodLabel;

        /** 每日服药次数文本（单位：次/日，如 "3"）；可空，null 时提示词按 "1" 拼接 */
        private String dailyFrequency;

        /** 计划服药时刻列表（格式 {@code HH:mm}）；可空，为 null 时提示词写「未设置」 */
        private List<String> times;

        /** 单次用量描述（如「每次 1 片」）；可空，null 时提示词写「未设置」 */
        private String doseText;

        /** 用药与进食关系的中文标签（如「餐前」「空腹」，非字典码）；可空，null 时提示词写「未指定」 */
        private String mealTimingLabel;

        /** 重复规则的中文描述文本（如「每天」「周一至周五」）；可空，null 时提示词写「每天」 */
        private String repeatWeekdaysText;
    }
}
