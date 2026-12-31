package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用药提醒 API 出参，字段与 {@link com.mediwise.entity.Reminder} 一致。
 * <p>对应 reminders 表的一条计划时刻记录；同一计划批次的多时点提醒共享 {@code planId}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class ReminderResponse {

    /** 提醒记录主键（reminders.id） */
    private Long id;

    /** 提醒归属用户 ID（药箱 owner） */
    private String ownerUserId;

    /** 创建 / 操作人用户 ID（本人创建等于 ownerUserId，家人代管时为代管人 ID） */
    private String actorUserId;

    /** 关联药箱条目 ID（user_medicines.id） */
    private Long userMedicineId;

    /** 药品名称（冗余展示字段） */
    private String medicineName;

    /** 计划服药时刻，格式 {@code HH:mm}（24 小时制） */
    private String time;

    /** 生效起始日期，格式 {@code yyyy-MM-dd}（创建时若当日该时刻已过则为明天，否则为今天） */
    private String startDate;

    /** 单次剂量数值（字符串形式数字，如 "1"，默认 "1"） */
    private String doseValue;

    /** 剂量单位（如「片」「粒」「次」，默认「次」） */
    private String doseUnit;

    /** 单次剂量展示文案（如「每次 1 片」），可空串 */
    private String doseText;

    /** 重复模式：{@code everyday} 每日（默认）/ {@code weekday} 工作日（周一至周五）/ {@code custom} 自定义星期 */
    private String repeatMode;

    /** 自定义星期 JSON 数组字符串（如 {@code ["1","3","5"]}，元素 "1"~"7" 表示周一至周日）；仅 {@code repeatMode=custom} 时有意义，可为 null */
    private String customWeekdays;

    /** 是否铃声通知（创建计划默认 false） */
    private Boolean notifyRing;

    /** 是否震动通知（创建计划默认 true） */
    private Boolean notifyVibrate;

    /** 每日服药次数（单位：次/日，与所属计划批次频次一致） */
    private Integer dailyFrequency;

    /** 餐次关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹 */
    private String mealTiming;

    /** 同一药品计划批次 ID（格式 {@code plan_<userMedicineId>_<时间戳>}） */
    private String planId;

    /** 是否启用：true 启用 / false 已软停用（常规列表仅返回 true） */
    private Boolean enabled;

    /** 最近更新时间（LocalDateTime，可空） */
    private LocalDateTime updatedAt;

    /** 提醒创建时间（LocalDateTime，序列化为 ISO 日期时间字符串） */
    private LocalDateTime createdAt;
}