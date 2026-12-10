package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服药打卡记录，对应表 {@code reminder_logs}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("reminder_logs")
public class ReminderLog {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联提醒 id */
    private Long reminderId;

    /** 打卡日期 yyyy-MM-dd */
    private String date;

    /** 打卡归属用户 */
    private String ownerUserId;

    /** 实际操作人 */
    private String actorUserId;

    /** 实际服药时间 */
    private LocalDateTime takenAt;
}