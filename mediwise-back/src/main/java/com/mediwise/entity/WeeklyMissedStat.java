package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 周服药依从性（漏服）统计快照，对应表 {@code weekly_missed_stats}。
 * <p>由定时任务按 Asia/Shanghai 本周窗口汇总并覆盖更新；统计范围为本周一至当天已生效且应提醒的计划次数。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("weekly_missed_stats")
public class WeeklyMissedStat {

    /** 业务主键，固定为 {@code <ownerUserId>_<weekStart>}（IdType.INPUT），保证同一用户同一周只有一行 */
    @TableId(type = IdType.INPUT)
    private String id;

    /** 统计归属用户 id（药箱 owner），用于按用户查询周列表 */
    private String ownerUserId;

    /** 本周开始日期（周一），字符串格式 {@code yyyy-MM-dd} */
    private String weekStart;

    /** 本周结束日期（周日），字符串格式 {@code yyyy-MM-dd}；定时任务运行时代表本周完整窗口边界 */
    private String weekEnd;

    /** 本周截至统计时点按重复规则应服药的总次数 */
    private Integer statsTotal;

    /** 本周截至统计时点已打卡次数（取自提醒打卡记录条数） */
    private Integer statsOk;

    /** 漏服次数，计算口径为 statsTotal - statsOk */
    private Integer statsMissed;

    /** 依从率整数百分比（0～100）：应服次数大于 0 时为 statsOk / statsTotal × 100 向下取整，应服为 0 时为 100 */
    private Integer statsRate;

    /** 每日明细 JSON 数组字符串，每项含 date（yyyy-MM-dd）、total、taken、missed 四个字段，便于排查与前端扩展 */
    private String weeklyData;

    /** 统计记录首次生成时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；后续同周覆盖更新时保留原值 */
    private LocalDateTime createdAt;
}
