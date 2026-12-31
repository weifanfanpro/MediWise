package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服药打卡记录（服药事件流水），对应表 {@code reminder_logs}。
 * <p>参照 HL7 FHIR MedicationAdministration 独立于医嘱计划建模：自带药品名/时刻/剂量快照与稳定槽位键 {@code slotKey}，
 * 不随提醒修改或软删除而丢失；打卡防重按 {@code uk_log_slot(owner_user_id, date, slot_key)} 执行，旧唯一键保留兼容。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
@Data
@TableName("reminder_logs")
public class ReminderLog {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 被打卡提醒 id，对应 {@link Reminder} 的主键 id（关联 {@code reminders.id}） */
    private Long reminderId;

    /** 计划对应的打卡日期，字符串格式 {@code yyyy-MM-dd}；当前业务仅允许当天打卡 */
    private String date;

    /** 打卡归属（服药）用户 id，参与防重唯一键与周统计归属查询；数据库允许 null，业务写入会设置 */
    private String ownerUserId;

    /** 实际执行打卡的用户 id；当前打卡接口要求本人操作，因此等于 ownerUserId，数据库允许 null */
    private String actorUserId;

    /** 药箱条目 id 快照（对应 {@code user_medicines.id}），可空（兼容历史老数据） */
    private Long userMedicineId;

    /** 药品名称快照，写入时取自提醒/药箱快照；删除或改名提醒后历史药名仍可读 */
    private String medicineName;

    /** 计划服药时刻快照（HH:mm），参与槽位防重 */
    private String scheduleTime;

    /** 单次剂量文案快照（如“1片”） */
    private String doseText;

    /** 单次剂量数值快照（如“1”） */
    private String doseValue;

    /** 剂量单位快照（如“片”） */
    private String doseUnit;

    /** 稳定槽位键（格式 {@code u{userMedicineId}_{HH:mm}}，缺药箱 id 时回退 r{reminderId}_{HH:mm}），用于跨计划改期防重 */
    private String slotKey;

    /** 实际打卡提交时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），由服务端当前时间写入，可为 null */
    private LocalDateTime takenAt;
}
