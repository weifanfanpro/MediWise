package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 首页看板：当日提醒列表、服药流水与汇总计数。
 * <p>数据面向当前用户或其代管家人（由 targetUserId 解析 owner）；日期与状态判定以东八区当前时间为准。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class DashboardResponse {
    /** 今日提醒列表（查询条件为 start_date 不晚于今日，按计划时刻 time 升序排列） */
    private List<ReminderItem> reminders;

    /** 今日服药打卡流水列表（仅含已打卡记录） */
    private List<LogItem> logs;

    /** 今日提醒总条数（reminders 列表大小） */
    private Integer totalReminders;

    /** 今日已打卡提醒条数（按 reminderId 去重计数） */
    private Integer takenCount;

    /** 今日状态为已逾期（{@code overdue}）且未打卡的提醒条数 */
    private Integer overdueCount;

    /**
     * 首页看板单条提醒项：包含计划时点、当日状态与重排闹钟所需的重复规则。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    @Builder
    public static class ReminderItem {
        /** 提醒记录 ID（reminders.id） */
        private Long id;

        /** 药品名称（冗余展示字段） */
        private String medicineName;

        /** 计划服药时刻，格式 {@code HH:mm} */
        private String time;

        /** 单次剂量展示文案（如「1 片」） */
        private String doseText;

        /** 当日状态：{@code taken} 已服 / {@code notYet} 未到提醒窗口 / {@code due} 待服药（已进入提前提醒窗口）/ {@code overdue} 已逾期；窗口阈值由 mediwise.reminder 配置决定 */
        private String status;

        /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空 */
        private String mealTiming;

        /** everyday 每日 / weekday 工作日（周一至周五）/ custom 自定义星期，供打卡后重排下一次闹钟 */
        private String repeatMode;

        /** 自定义星期 JSON 数组字符串（如 {@code ["1","3","5"]}，元素 "1"~"7" 表示周一至周日）；仅 {@code repeatMode=custom} 时有意义，可为 null */
        private String customWeekdays;
    }

    /**
     * 首页看板当日打卡流水项。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    @Builder
    public static class LogItem {
        /** 关联提醒 ID（reminders.id） */
        private Long reminderId;

        /** 打卡归属日期，格式 {@code yyyy-MM-dd} */
        private String date;

        /** 实际打卡时间字符串（LocalDateTime.toString()，如 {@code 2026-12-29T08:05:00}）；异常数据未记录时间时为 null */
        private String takenAt;
    }
}
