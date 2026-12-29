package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 漏服统计：风险分、依从率与近 7 天（含今天）按日明细。
 * <p>统计范围按提醒生效日期与重复模式计算每日应服次数，并与打卡流水比对。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class MissedStatsResponse {
    /** 服药风险分（整数，基准 100 分，按累计漏服、连续漏服天数与近 3 天漏服情况扣分，分值越低代表漏服风险越高） */
    private Integer riskScore;

    /** 统计周期内按计划应服药总次数 */
    private Integer totalReminders;

    /** 统计周期内已打卡总次数 */
    private Integer takenCount;

    /** 统计周期内漏服次数（totalReminders - takenCount） */
    private Integer missedCount;

    /** 服药完成率百分比（整数 0-100，如 85 表示 85%；无应服提醒时默认为 100） */
    private Integer onTimeRate;

    /** 按日统计明细列表（近 7 天按日期升序） */
    private List<DayStat> dailyStats;

    /**
     * 单日服药统计明细。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    @Builder
    public static class DayStat {
        /** 统计日期，格式 {@code yyyy-MM-dd} */
        private String date;

        /** 当日按提醒规则应服药次数（仅计已到生效起始日的提醒） */
        private Integer total;

        /** 当日实际打卡次数 */
        private Integer taken;

        /** 当日漏服次数（total - taken） */
        private Integer missed;
    }
}
