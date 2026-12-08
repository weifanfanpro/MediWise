package com.mediwise.service;

import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.WeeklyMissedStat;

import java.util.List;
import java.util.Map;

public interface DashboardService {
    DashboardResponse getDashboard(String userId, String targetUserId);
    MissedStatsResponse getMissedStats(String userId, String targetUserId);
    List<Map<String, Object>> getLowStock(String userId, String targetUserId);
    Map<String, Object> getLowStockSummary(String userId, String targetUserId);
    List<Map<String, Object>> getHistory(String userId, String targetUserId, Integer days);
    List<WeeklyMissedStat> getWeeklyStats(String userId);
    WeeklyMissedStat getWeeklyStatById(String id);

    /** 带归属校验：只能读取本人的周统计。 */
    WeeklyMissedStat getWeeklyStatById(String userId, String id);
}
