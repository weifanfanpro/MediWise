package com.mediwise.service;

import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.WeeklyMissedStat;

import java.util.List;
import java.util.Map;

/**
 * 首页看板：今日提醒、漏服统计、低库存与服药历史。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface DashboardService {

    /**
     * 今日看板数据。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 看板聚合
     */
    DashboardResponse getDashboard(String userId, String targetUserId);

    /**
     * 近一周漏服 / 依从统计。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 统计结果
     */
    MissedStatsResponse getMissedStats(String userId, String targetUserId);

    /**
     * 低库存药品列表。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 低库存条目
     */
    List<Map<String, Object>> getLowStock(String userId, String targetUserId);

    /**
     * 低库存摘要（条数 + Top N）。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 摘要 Map
     */
    Map<String, Object> getLowStockSummary(String userId, String targetUserId);

    /**
     * 服药历史列表。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @param days         回溯天数
     * @return 历史记录
     */
    List<Map<String, Object>> getHistory(String userId, String targetUserId, Integer days);

    /**
     * 当前用户的周统计列表。
     *
     * @param userId 当前用户
     * @return 周统计实体列表
     */
    List<WeeklyMissedStat> getWeeklyStats(String userId);

    /**
     * 按 id 查询周统计（无归属校验，管理或内部用）。
     *
     * @param id 统计主键
     * @return 周统计
     */
    WeeklyMissedStat getWeeklyStatById(String id);

    /**
     * 带归属校验的周统计详情。
     *
     * @param userId 当前用户
     * @param id     统计主键
     * @return 周统计
     */
    WeeklyMissedStat getWeeklyStatById(String userId, String id);
}