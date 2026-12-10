package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用药提醒计划单条时刻，对应表 {@code reminders}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("reminders")
public class Reminder {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提醒归属用户（药箱 owner） */
    private String ownerUserId;

    /** 创建 / 操作人 */
    private String actorUserId;

    /** 关联药箱条目 id */
    private Long userMedicineId;

    /** 药品名称（冗余便于展示） */
    private String medicineName;

    /** 计划服药时刻 HH:mm */
    private String time;

    /** 生效起始日期 yyyy-MM-dd */
    private String startDate;

    /** 单次剂量数值 */
    private String doseValue;

    /** 剂量单位 */
    private String doseUnit;

    /** 剂量展示文案 */
    private String doseText;

    /** 重复模式：每日 / 工作日 / 自定义等 */
    private String repeatMode;

    /** 自定义星期 JSON 数组字符串 */
    private String customWeekdays;

    /** 是否铃声通知 */
    private Boolean notifyRing;

    /** 是否震动通知 */
    private Boolean notifyVibrate;

    /** 每日次数（与计划批次关联） */
    private Integer dailyFrequency;

    /** 餐次关系 */
    private String mealTiming;

    /** 同一药品计划批次 id */
    private String planId;

    /** 创建时间 */
    private LocalDateTime createdAt;
}