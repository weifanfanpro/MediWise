package com.mediwise.schedule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.config.ReminderProperties;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.WeeklyMissedStat;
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

    private final ReminderMapper reminderMapper;
    private final WeeklyMissedStatMapper weeklyMissedStatMapper;
    private final DashboardService dashboardService;
    private final ReminderProperties reminderProperties;

    /**
     * 汇总所有有提醒用户的本周漏服统计并落库。
     * cron 来自 Nacos mediwise.yaml，修改后需重启（或配合 SchedulingConfigurer 热更新）。
     */
    @Scheduled(cron = "${mediwise.reminder.missed-stats-cron:0 5 0 * * ?}")
    public void aggregateWeeklyMissedStats() {
        log.info("开始周漏服统计任务，规则窗口：提前{}分钟 / 逾期{}分钟后，cron={}",
                reminderProperties.getDueAheadMinutes(),
                reminderProperties.getOverdueAfterMinutes(),
                reminderProperties.getMissedStatsCron());

        // 取所有有提醒的用户，避免全表扫 users
        List<Reminder> allReminders = reminderMapper.selectList(new LambdaQueryWrapper<>());
        Set<String> ownerIds = allReminders.stream()
                .map(Reminder::getOwnerUserId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toSet());

        String weekStart = com.mediwise.common.util.ChinaTimeUtil.weekStartString();
        String weekEnd = com.mediwise.common.util.ChinaTimeUtil.weekEndString();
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

    /** 按用户写入/覆盖本周统计行。 */
    private void persistWeeklyStat(String ownerId, String weekStart, String weekEnd) {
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
