package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("reminder_logs")
public class ReminderLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reminderId;
    private String date;
    private String ownerUserId;
    private String actorUserId;
    private LocalDateTime takenAt;
}
