package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 周依从性统计快照，对应表 {@code weekly_missed_stats}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("weekly_missed_stats")
public class WeeklyMissedStat {

    /** 主键（业务生成） */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 统计归属用户 */
    private String ownerUserId;

    /** 周起始日期 */
    private String weekStart;

    /** 周结束日期 */
    private String weekEnd;

    /** 本周应服药次数合计 */
    private Integer statsTotal;

    /** 按时打卡次数 */
    private Integer statsOk;

    /** 漏服次数 */
    private Integer statsMissed;

    /** 依从率百分比 */
    private Integer statsRate;

    /** 每日明细 JSON */
    private String weeklyData;

    /** 生成时间 */
    private LocalDateTime createdAt;
}