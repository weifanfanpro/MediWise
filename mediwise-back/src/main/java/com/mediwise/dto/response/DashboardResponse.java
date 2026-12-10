package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 首页看板：当日提醒列表、服药流水与汇总计数。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class DashboardResponse {
    private List<ReminderItem> reminders;
    private List<LogItem> logs;
    private Integer totalReminders;
    private Integer takenCount;
    private Integer overdueCount;

    @Data
    @Builder
    public static class ReminderItem {
        private Long id;
        private String medicineName;
        private String time;
        private String doseText;
        private String status;
        private String mealTiming;
        /** everyday / weekday / custom，供打卡后重排下一次闹钟 */
        private String repeatMode;
        private String customWeekdays;
    }

    @Data
    @Builder
    public static class LogItem {
        private Long reminderId;
        private String date;
        private String takenAt;
    }
}
