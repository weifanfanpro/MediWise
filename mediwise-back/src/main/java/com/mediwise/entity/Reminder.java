package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用药提醒计划中的单条服药时刻，对应表 {@code reminders}。
 * <p>一个用药计划按多个时刻拆成多行并通过 {@code planId} 关联同一批次；修改计划按时刻差量更新复用原行 id，
 * 不再删除关联打卡日志；移除的时刻通过 {@code enabled=false} 软停用。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
@Data
@TableName("reminders")
public class Reminder {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提醒归属（服药）用户 id，对应药箱条目 {@link UserMedicine} 的归属用户 id；仅本人打卡 */
    private String ownerUserId;

    /** 提醒创建/代操作人用户 id；本人创建时等于 ownerUserId，家人代添加激活时记录代添加人 */
    private String actorUserId;

    /** 关联药箱条目 id（{@code user_medicines.id}），用于余量扣减与计划重建；数据库允许 null */
    private Long userMedicineId;

    /** 药品名称快照（冗余自药箱条目，避免查询联表）；药箱名称后续变更不会自动同步，可为 null */
    private String medicineName;

    /** 计划服药时刻，字符串格式 {@code HH:mm}（24 小时制，按 Asia/Shanghai 时区解释） */
    private String time;

    /** 生效起始日期，字符串格式 {@code yyyy-MM-dd}；新建计划若当日该时刻已过则取次日，未设置时可为 null */
    private String startDate;

    /** 单次剂量数值的字符串形式（如“1”“0.5”），默认“1”；可量化药品打卡时按数值解析扣减余量 */
    private String doseValue;

    /** 剂量单位（如片、粒、ml 等），未指定时默认“次”；可为 null */
    private String doseUnit;

    /** 单次剂量完整展示文案（如“1片”），用于通知与列表展示，未填写时通常为空串 */
    private String doseText;

    /** 重复模式：everyday 每天 / weekday 工作日（周一至周五）/ custom 自定义星期；默认 everyday */
    private String repeatMode;

    /** 自定义星期 JSON 字符串数组（如 {@code ["1","3","5"]}），数字 1～7 依次代表周一至周日；非 custom 或未指定时可为 null */
    private String customWeekdays;

    /** 是否响铃提醒：true 响铃 / false 静音，默认 false */
    private Boolean notifyRing;

    /** 是否震动提醒：true 震动 / false 不震动，默认 true */
    private Boolean notifyVibrate;

    /** 所属计划每日总服药次数（同一 planId 各行重复保存该计划级次数），默认 1 */
    private Integer dailyFrequency;

    /** 餐时关系：none 无特殊要求 / before 饭前 / after 饭后 / empty 空腹；默认 none */
    private String mealTiming;

    /** 同一次计划创建的批次 id（格式如 {@code plan_<药箱id>_<毫秒时间戳>}），用于把多个时刻归为一组；历史单条数据可为 null */
    private String planId;

    /** 是否启用：true 启用（参与首页/闹钟/列表） / false 已软停用；新建默认 true */
    private Boolean enabled = true;

    /** 最近更新时间（MySQL DATETIME），修改或软停用时刷新；历史数据可为 null */
    private LocalDateTime updatedAt;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;
}
