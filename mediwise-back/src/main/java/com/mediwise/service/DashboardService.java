package com.mediwise.service;

import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.WeeklyMissedStat;

import java.util.List;
import java.util.Map;

/**
 * 首页看板服务：今日提醒、漏服统计、低库存估算与服药历史。
 * <p>日期与时间均按中国时区（{@code ChinaTimeUtil}）计算；凡带 {@code targetUserId} 的方法均通过家庭关系服务解析数据归属人：
 * {@code targetUserId} 为空或等于本人时查本人数据，否则须与目标用户存在已接受（accepted）的家庭绑定关系。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface DashboardService {

    /**
     * 查询今日看板聚合数据：开始日期不晚于今天的提醒列表、今日打卡日志及状态汇总。
     * <p>每条提醒状态优先看今日是否有打卡记录：有则为 {@code taken}；无则按计划时刻与当前时刻分钟差判定为
     * {@code notYet}（早于提前窗口）/ {@code due}（提前窗口至宽限期）/ {@code overdue}（超过宽限期，计入 overdueCount），窗口分钟数取配置 {@code mediwise.reminder}。</p>
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为 null、空白或等于本人时查本人
     * @return 今日看板聚合（reminders、logs、totalReminders、takenCount、overdueCount）
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受的家庭绑定关系时抛出
     */
    DashboardResponse getDashboard(String userId, String targetUserId);

    /**
     * 统计本周起始日至今天（位于最近 7 天窗口内）的服药计划完成与漏服情况，并计算服药依从得分 {@code riskScore}。
     * <p>按各提醒重复规则（{@code everyday} 每天 / {@code weekday} 周一至周五 / {@code custom} 自定义星期）推算每日应服次数；
     * {@code onTimeRate} 为整数百分比（无计划应服次数时默认 100）。riskScore 以 100 分为基准按漏服次数（上限 40）、连续漏服天数（上限 24）、近 3 天漏服（上限 12）扣分，最低 24 分。</p>
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为空或等于本人时查本人
     * @return 近一周漏服统计结果（riskScore、totalReminders、takenCount、missedCount、onTimeRate 与逐日明细 dailyStats）
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受的家庭绑定关系时抛出
     */
    MissedStatsResponse getMissedStats(String userId, String targetUserId);

    /**
     * 估算剩余可服用天数不超过配置阈值的低库存药品列表。
     * <p>仅统计 {@code isQuantifiable=true} 且 {@code totalAmountText} 非空的药箱条目；从总量文本提取数字、按各提醒单次剂量×重复频率权重估算日均用量，
     * 日均用量 &gt; 0 且剩余天数向下取整后 ≤ 配置阈值（lowStockDaysThreshold）时入选；结果未显式排序。</p>
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为空或等于本人时查本人
     * @return 低库存条目列表，每项含 {@code id}、{@code name}、{@code totalAmountText}、{@code daysLeft}（整数天）
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受的家庭绑定关系时抛出
     */
    List<Map<String, Object>> getLowStock(String userId, String targetUserId);

    /**
     * 查询低库存摘要，供首页卡片预览使用。
     * <p>复用 {@link #getLowStock} 结果，仅截取列表前 5 条作为 {@code top} 预览。</p>
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为空或等于本人时查本人
     * @return 摘要 Map：{@code thresholdDays}（低库存阈值天数）、{@code count}（低库存总条数）、{@code top}（最多 5 条预览列表）
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受的家庭绑定关系时抛出
     */
    Map<String, Object> getLowStockSummary(String userId, String targetUserId);

    /**
     * 查询指定回溯天数内的服药打卡历史，按打卡时间 {@code takenAt} 倒序排列。
     *
     * @param userId       当前登录用户主键
     * @param targetUserId 可选代查的家人用户主键；为空或等于本人时查本人
     * @param days         回溯天数（查询 [今天 - days, 今天] 闭区间）；传 null 时使用配置的默认天数 {@code historyDefaultDays}
     * @return 历史记录列表，每项含 {@code id}、{@code reminderId}、{@code medicineName}（提醒已删时回退为空串）、{@code date}、{@code takenAt}
     * @throws com.mediwise.common.exception.BizException 指定 targetUserId 但双方未建立已接受的家庭绑定关系时抛出
     */
    List<Map<String, Object>> getHistory(String userId, String targetUserId, Integer days);

    /**
     * 查询当前用户本人的周统计记录（预计算结果），按周起始日期倒序排列；不支持通过 targetUserId 代查家人。
     *
     * @param userId 当前登录用户主键（作为 ownerUserId 精确过滤）
     * @return 周统计实体列表，无记录时返回空列表
     */
    List<WeeklyMissedStat> getWeeklyStats(String userId);

    /**
     * 按主键直接查询周统计，不做任何归属或权限校验（仅供管理端或内部模块调用）。
     *
     * @param id 周统计主键（业务生成，非自增）
     * @return 周统计实体；记录不存在时返回 null，不抛异常
     */
    WeeklyMissedStat getWeeklyStatById(String id);

    /**
     * 按主键查询周统计并做归属校验，供 C 端用户查看详情。
     * <p>历史遗留 {@code ownerUserId} 为 null 的记录视为公共数据不拦截；非空时必须等于当前登录用户。</p>
     *
     * @param userId 当前登录用户主键
     * @param id     周统计主键
     * @return 通过归属校验的周统计实体（非 null）
     * @throws com.mediwise.common.exception.BizException 统计记录不存在（{@code STAT_NOT_FOUND}）或归属他人（{@code PERMISSION_VIEW_STATS}）时抛出
     */
    WeeklyMissedStat getWeeklyStatById(String userId, String id);
}
