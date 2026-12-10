package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 漏服统计：风险分、依从率与按日明细。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class MissedStatsResponse {
    private Integer riskScore;
    private Integer totalReminders;
    private Integer takenCount;
    private Integer missedCount;
    private Integer onTimeRate;
    private List<DayStat> dailyStats;

    @Data
    @Builder
    public static class DayStat {
        private String date;
        private Integer total;
        private Integer taken;
        private Integer missed;
    }
}
