package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服药打卡记录，对应表 {@code reminder_logs}。
 * <p>唯一键为（reminder_id, date, owner_user_id），同一归属用户对单条提醒每天只能成功打卡一次；重复打卡直接返回不重复加分。</p>
 *
 * @author mediwise
 * @date 2026/12/10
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

    /** 实际打卡提交时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），由服务端当前时间写入，可为 null */
    private LocalDateTime takenAt;
}
