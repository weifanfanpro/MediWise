package com.mediwise.dto.request;

import lombok.Data;

import java.util.List;

/**
 * 请 AI 评估提醒计划是否合理（可开关思考与联网）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CheckReminderPlanRequest {
    private Boolean enableThinking;
    private Boolean enableSearch;
    private PlanInfo plan;

    @Data
    public static class PlanInfo {
        private String drugName;
        private String usageMethodLabel;
        private String dailyFrequency;
        private List<String> times;
        private String doseText;
        private String mealTimingLabel;
        private String repeatWeekdaysText;
    }
}
