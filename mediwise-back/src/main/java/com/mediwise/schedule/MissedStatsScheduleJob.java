package com.mediwise.schedule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.config.ReminderProperties;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.ReminderLog;
import com.mediwise.entity.WeeklyMissedStat;
import com.mediwise.mapper.ReminderLogMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.WeeklyMissedStatMapper;
import com.mediwise.service.DashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 周漏服统计定时任务。
 * <p>触发时间由配置 {@code mediwise.reminder.missed-stats-cron} 控制，
 * 不在代码里写死 cron 表达式。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MissedStatsScheduleJob {

    /** 用药提醒 Mapper，用于查询存在启用或历史提醒的用户主键 */
    private final ReminderMapper reminderMapper;
    /** 服药打卡日志 Mapper，补充本周有打卡但提醒已删除用户的统计归属 */
    private final ReminderLogMapper reminderLogMapper;
    /** 周漏服统计 Mapper，负责统计结果的查询与写入/更新 */
    private final WeeklyMissedStatMapper weeklyMissedStatMapper;
    /** 看板统计服务，负责按服药窗口规则计算单用户的漏服与准时率数据 */
    private final DashboardService dashboardService;
    /** 提醒规则配置（窗口分钟数与 cron 表达式），主要用于日志展示规则参数 */
    private final ReminderProperties reminderProperties;

    /**
     * 汇总所有有提醒用户的本周漏服统计并落库。
     * <p>按 {@code ownerId_weekStart} 主键做幂等覆盖（存在即更新，不存在则插入）；
     * 单个用户统计失败仅记录 warn 日志并继续处理后续用户，不影响整体批次。</p>
     * <p>cron 来自 Nacos mediwise.yaml（默认每天 00:05），修改后需重启（或配合 SchedulingConfigurer 热更新）。</p>
     */
    @Scheduled(cron = "${mediwise.reminder.missed-stats-cron:0 5 0 * * ?}")
    public void aggregateWeeklyMissedStats() {
        log.info("开始周漏服统计任务，规则窗口：提前{}分钟 / 逾期{}分钟后，cron={}",
                reminderProperties.getDueAheadMinutes(),
                reminderProperties.getOverdueAfterMinutes(),
                reminderProperties.getMissedStatsCron());

        // 统计用户取「现存提醒归属人 ∪ 本周有打卡日志的归属人」，避免当天删光提醒后漏更新周统计
        List<Reminder> allReminders = reminderMapper.selectList(new LambdaQueryWrapper<>());
        Set<String> ownerIds = allReminders.stream()
                .map(Reminder::getOwnerUserId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toCollection(java.util.HashSet::new));

        String weekStart = com.mediwise.common.util.ChinaTimeUtil.weekStartString();
        String weekEnd = com.mediwise.common.util.ChinaTimeUtil.weekEndString();
        try {
            List<ReminderLog> weekLogs = reminderLogMapper.selectList(new LambdaQueryWrapper<ReminderLog>()
                    .ge(ReminderLog::getDate, weekStart).le(ReminderLog::getDate, weekEnd));
            for (ReminderLog log : weekLogs) {
                if (log.getOwnerUserId() != null && !log.getOwnerUserId().isBlank()) {
                    ownerIds.add(log.getOwnerUserId());
                }
            }
        } catch (Exception e) {
            log.warn("周漏服统计读取本周打卡用户失败，仅按现存提醒统计: {}", e.getMessage());
        }
        int success = 0;
        for (String ownerId : ownerIds) {
            try {
                persistWeeklyStat(ownerId, weekStart, weekEnd);
                success++;
            } catch (Exception e) {
                log.warn("周漏服统计失败 userId={}: {}", ownerId, e.getMessage());
            }
        }
        log.info("周漏服统计任务结束：用户数={} 成功={}", ownerIds.size(), success);
    }

    /**
     * 按用户写入或覆盖本周统计行（主键为 {@code ownerId + "_" + weekStart}）。
     *
     * @param ownerId   药品所属用户（服药人）主键
     * @param weekStart 本周周一日期，格式 {@code yyyy-MM-dd}
     * @param weekEnd   本周周日日期，格式 {@code yyyy-MM-dd}
     */
    private void persistWeeklyStat(String ownerId, String weekStart, String weekEnd) {
        // targetUserId 传 null 表示查询本人数据；统计口径为本周一至今天，而非预填未来几天的整周数据
        MissedStatsResponse stats = dashboardService.getMissedStats(ownerId, null);
        String id = ownerId + "_" + weekStart;

        WeeklyMissedStat existing = weeklyMissedStatMapper.selectById(id);
        WeeklyMissedStat row = existing != null ? existing : new WeeklyMissedStat();
        row.setId(id);
        row.setOwnerUserId(ownerId);
        row.setWeekStart(weekStart);
        row.setWeekEnd(weekEnd);
        row.setStatsTotal(stats.getTotalReminders());
        row.setStatsOk(stats.getTakenCount());
        row.setStatsMissed(stats.getMissedCount());
        row.setStatsRate(stats.getOnTimeRate());
        // 简单序列化每日明细，便于排查
        row.setWeeklyData(com.alibaba.fastjson2.JSON.toJSONString(stats.getDailyStats()));
        if (existing == null) {
            row.setCreatedAt(LocalDateTime.now());
            weeklyMissedStatMapper.insert(row);
        } else {
            weeklyMissedStatMapper.updateById(row);
        }
    }
}
