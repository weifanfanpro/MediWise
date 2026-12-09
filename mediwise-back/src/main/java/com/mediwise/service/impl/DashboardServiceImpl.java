package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.config.ReminderProperties;
import com.mediwise.dto.response.DashboardResponse;
import com.mediwise.dto.response.MissedStatsResponse;
import com.mediwise.entity.*;
import com.mediwise.mapper.*;
import com.mediwise.service.DashboardService;
import com.mediwise.service.FamilyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static com.mediwise.common.constant.AppConstants.*;

@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final ReminderMapper reminderMapper;
    private final ReminderLogMapper reminderLogMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final WeeklyMissedStatMapper weeklyMissedStatMapper;
    private final FamilyService familyService;
    /** 提醒窗口 / 低库存等可配置规则，见 mediwise.reminder.* */
    private final ReminderProperties reminderProperties;

    @Override
    public DashboardResponse getDashboard(String userId, String targetUserId) {
        String ownerUserId = targetUserId != null ? targetUserId : userId;
        if (targetUserId != null && !targetUserId.equals(userId)) {
            familyService.ensureAccepted(userId, targetUserId);
        }

        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();
        String nowTime = com.mediwise.common.util.ChinaTimeUtil.currentTimeString();

        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .le(Reminder::getStartDate, today)
                        .orderByAsc(Reminder::getTime));

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .eq(ReminderLog::getDate, today));

        Set<Long> takenReminderIds = logs.stream()
                .map(ReminderLog::getReminderId)
                .collect(Collectors.toSet());

        List<DashboardResponse.ReminderItem> reminderItems = new ArrayList<>();
        int overdueCount = 0;

        for (Reminder reminder : reminders) {
            String status;
            if (takenReminderIds.contains(reminder.getId())) {
                status = STATUS_TAKEN;
            } else {
                status = resolveReminderStatus(reminder.getTime(), nowTime);
                if (STATUS_OVERDUE.equals(status)) {
                    overdueCount++;
                }
            }

            reminderItems.add(DashboardResponse.ReminderItem.builder()
                    .id(reminder.getId())
                    .medicineName(reminder.getMedicineName())
                    .time(reminder.getTime())
                    .doseText(reminder.getDoseText())
                    .status(status)
                    .mealTiming(reminder.getMealTiming())
                    .repeatMode(reminder.getRepeatMode())
                    .customWeekdays(reminder.getCustomWeekdays())
                    .build());
        }

        List<DashboardResponse.LogItem> logItems = logs.stream()
                .map(log -> DashboardResponse.LogItem.builder()
                        .reminderId(log.getReminderId())
                        .date(log.getDate())
                        .takenAt(log.getTakenAt() != null ? log.getTakenAt().toString() : null)
                        .build())
                .collect(Collectors.toList());

        return DashboardResponse.builder()
                .reminders(reminderItems)
                .logs(logItems)
                .totalReminders(reminders.size())
                .takenCount(takenReminderIds.size())
                .overdueCount(overdueCount)
                .build();
    }

    @Override
    public MissedStatsResponse getMissedStats(String userId, String targetUserId) {
        String ownerUserId = targetUserId != null ? targetUserId : userId;
        if (targetUserId != null && !targetUserId.equals(userId)) {
            familyService.ensureAccepted(userId, targetUserId);
        }

        String weekStart = com.mediwise.common.util.ChinaTimeUtil.weekStartString();
        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();

        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .le(Reminder::getStartDate, today));

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .ge(ReminderLog::getDate, weekStart)
                        .le(ReminderLog::getDate, today));

        int totalReminders = 0;
        int takenCount = 0;
        List<MissedStatsResponse.DayStat> dailyStats = new ArrayList<>();

        for (int i = 0; i < 7; i++) {
            String date = com.mediwise.common.util.ChinaTimeUtil.todayPlusDays(i - 6);
            if (date.compareTo(weekStart) < 0) continue;

            int dayTotal = 0;
            for (Reminder reminder : reminders) {
                if (reminder.getStartDate().compareTo(date) <= 0) {
                    if (shouldRemindOnDate(reminder, date)) {
                        dayTotal++;
                    }
                }
            }

            long dayTaken = logs.stream()
                    .filter(log -> log.getDate().equals(date))
                    .count();

            totalReminders += dayTotal;
            takenCount += (int) dayTaken;

            dailyStats.add(MissedStatsResponse.DayStat.builder()
                    .date(date)
                    .total(dayTotal)
                    .taken((int) dayTaken)
                    .missed(dayTotal - (int) dayTaken)
                    .build());
        }

        int missedCount = totalReminders - takenCount;
        int onTimeRate = totalReminders > 0 ? (int) ((double) takenCount / totalReminders * 100) : 100;
        int riskScore = calculateRiskScore(missedCount, dailyStats);

        return MissedStatsResponse.builder()
                .riskScore(riskScore)
                .totalReminders(totalReminders)
                .takenCount(takenCount)
                .missedCount(missedCount)
                .onTimeRate(onTimeRate)
                .dailyStats(dailyStats)
                .build();
    }

    @Override
    public Map<String, Object> getLowStockSummary(String userId, String targetUserId) {
        List<Map<String, Object>> lowStock = getLowStock(userId, targetUserId);
        Map<String, Object> summary = new HashMap<>();
        summary.put("thresholdDays", reminderProperties.getLowStockDaysThreshold());
        summary.put("count", lowStock.size());
        summary.put("top", lowStock.stream().limit(5).collect(Collectors.toList()));
        return summary;
    }

    @Override
    public List<Map<String, Object>> getLowStock(String userId, String targetUserId) {
        String ownerUserId = targetUserId != null ? targetUserId : userId;
        if (targetUserId != null && !targetUserId.equals(userId)) {
            familyService.ensureAccepted(userId, targetUserId);
        }

        List<UserMedicine> medicines = userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>()
                        .eq(UserMedicine::getOwnerUserId, ownerUserId)
                        .eq(UserMedicine::getIsQuantifiable, true));

        List<Map<String, Object>> lowStock = new ArrayList<>();
        for (UserMedicine medicine : medicines) {
            if (medicine.getTotalAmountText() == null) continue;
            double total = parseTotalAmount(medicine.getTotalAmountText());
            List<Reminder> reminders = reminderMapper.selectList(
                    new LambdaQueryWrapper<Reminder>()
                            .eq(Reminder::getUserMedicineId, medicine.getId()));

            double dailyUse = 0;
            for (Reminder r : reminders) {
                try {
                    double dose = Double.parseDouble(r.getDoseValue());
                    double weight = getFrequencyWeight(r);
                    dailyUse += dose * weight;
                } catch (Exception ignored) {}
            }

            if (dailyUse > 0) {
                int daysLeft = (int) (total / dailyUse);
                if (daysLeft <= reminderProperties.getLowStockDaysThreshold()) {
                    Map<String, Object> item = new HashMap<>();
                    item.put("id", medicine.getId());
                    item.put("name", medicine.getName());
                    item.put("totalAmountText", medicine.getTotalAmountText());
                    item.put("daysLeft", daysLeft);
                    lowStock.add(item);
                }
            }
        }
        return lowStock;
    }

    @Override
    public List<Map<String, Object>> getHistory(String userId, String targetUserId, Integer days) {
        String ownerUserId = targetUserId != null ? targetUserId : userId;
        if (targetUserId != null && !targetUserId.equals(userId)) {
            familyService.ensureAccepted(userId, targetUserId);
        }

        int d = days != null ? days : reminderProperties.getHistoryDefaultDays();
        String fromDate = com.mediwise.common.util.ChinaTimeUtil.todayPlusDays(-d);
        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .ge(ReminderLog::getDate, fromDate)
                        .le(ReminderLog::getDate, today)
                        .orderByDesc(ReminderLog::getTakenAt));

        List<Map<String, Object>> result = new ArrayList<>();
        for (ReminderLog log : logs) {
            Reminder reminder = reminderMapper.selectById(log.getReminderId());
            Map<String, Object> item = new HashMap<>();
            item.put("id", log.getId());
            item.put("reminderId", log.getReminderId());
            item.put("medicineName", reminder != null ? reminder.getMedicineName() : "");
            item.put("date", log.getDate());
            item.put("takenAt", log.getTakenAt() != null ? log.getTakenAt().toString() : null);
            result.add(item);
        }
        return result;
    }

    @Override
    public List<WeeklyMissedStat> getWeeklyStats(String userId) {
        return weeklyMissedStatMapper.selectList(
                new LambdaQueryWrapper<WeeklyMissedStat>()
                        .eq(WeeklyMissedStat::getOwnerUserId, userId)
                        .orderByDesc(WeeklyMissedStat::getWeekStart));
    }

    @Override
    public WeeklyMissedStat getWeeklyStatById(String id) {
        return weeklyMissedStatMapper.selectById(id);
    }

    @Override
    public WeeklyMissedStat getWeeklyStatById(String userId, String id) {
        WeeklyMissedStat stat = weeklyMissedStatMapper.selectById(id);
        if (stat == null) {
            throw new BizException("统计数据不存在");
        }
        String owner = stat.getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            throw new BizException("无权查看该统计数据");
        }
        return stat;
    }

    /**
     * 按配置窗口判定提醒状态。
     * <p>{@code delta} = 当前时刻相对计划服药时间的分钟差（正数表示已过点）。</p>
     *
     * @param reminderTime 计划时间 HH:mm
     * @param nowTime      当前时间 HH:mm
     * @return notYet / due / overdue
     */
    private String resolveReminderStatus(String reminderTime, String nowTime) {
        long delta = com.mediwise.common.util.ChinaTimeUtil.minutesBetween(reminderTime, nowTime);
        int ahead = Math.max(0, reminderProperties.getDueAheadMinutes());
        int grace = Math.max(0, reminderProperties.getOverdueAfterMinutes());
        if (delta < -ahead) {
            return STATUS_NOT_YET;
        }
        if (delta <= grace) {
            return STATUS_DUE;
        }
        return STATUS_OVERDUE;
    }

    private boolean shouldRemindOnDate(Reminder reminder, String date) {
        int dayOfWeek = com.mediwise.common.util.ChinaTimeUtil.parseDate(date).getDayOfWeek().getValue();
        return switch (reminder.getRepeatMode()) {
            case REPEAT_EVERYDAY -> true;
            case REPEAT_WEEKDAY -> dayOfWeek <= 5;
            case REPEAT_CUSTOM -> {
                if (reminder.getCustomWeekdays() != null) {
                    List<String> days = com.alibaba.fastjson2.JSON.parseArray(reminder.getCustomWeekdays(), String.class);
                    yield days.contains(String.valueOf(dayOfWeek));
                }
                yield false;
            }
            default -> false;
        };
    }

    private double getFrequencyWeight(Reminder reminder) {
        return switch (reminder.getRepeatMode()) {
            case REPEAT_EVERYDAY -> 1.0;
            case REPEAT_WEEKDAY -> 5.0 / 7;
            case REPEAT_CUSTOM -> {
                if (reminder.getCustomWeekdays() != null) {
                    List<String> days = com.alibaba.fastjson2.JSON.parseArray(reminder.getCustomWeekdays(), String.class);
                    yield days.size() / 7.0;
                }
                yield 0;
            }
            default -> 0;
        };
    }

    private int calculateRiskScore(int missedCount, List<MissedStatsResponse.DayStat> dailyStats) {
        int riskByMissed = Math.min(40, missedCount * 8);

        int consecutiveMissed = 0;
        for (int i = dailyStats.size() - 1; i >= 0; i--) {
            if (dailyStats.get(i).getMissed() > 0) {
                consecutiveMissed++;
            } else {
                break;
            }
        }
        int riskByStreak = Math.min(24, consecutiveMissed * 8);

        int riskByTrend = 0;
        if (dailyStats.size() >= 3) {
            int recent3 = 0;
            for (int i = dailyStats.size() - 3; i < dailyStats.size(); i++) {
                recent3 += dailyStats.get(i).getMissed();
            }
            riskByTrend = Math.min(12, recent3 * 4);
        }

        return 100 - riskByMissed - riskByStreak - riskByTrend;
    }

    private double parseTotalAmount(String totalText) {
        String numStr = totalText.replaceAll("[^0-9.]", "");
        return numStr.isEmpty() ? 0 : Double.parseDouble(numStr);
    }
}
