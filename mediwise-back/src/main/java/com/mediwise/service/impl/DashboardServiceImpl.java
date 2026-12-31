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
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 首页看板服务实现：今日提醒状态聚合、近一周漏服统计、低库存估算与服药历史查询。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    /** 提醒计划 Mapper，查询用户提醒规则 */
    private final ReminderMapper reminderMapper;
    /** 服药打卡记录 Mapper，查询当日及历史打卡明细 */
    private final ReminderLogMapper reminderLogMapper;
    /** 用户药箱 Mapper，查询可量化药品以估算剩余库存 */
    private final UserMedicineMapper userMedicineMapper;
    /** 周漏服统计 Mapper，查询定时任务预计算的周维度统计 */
    private final WeeklyMissedStatMapper weeklyMissedStatMapper;
    /** 家庭关系服务，用于代查家人数据时的归属解析与权限校验 */
    private final FamilyService familyService;
    /** 提醒窗口 / 低库存阈值 / 历史回溯天数等可配置规则，见 {@code mediwise.reminder.*} */
    private final ReminderProperties reminderProperties;

    /**
     * {@inheritDoc}
     * <p>实现：先校验家庭访问权限并解析归属用户，查询开始日期不晚于今天的提醒及当日打卡记录；已打卡优先标记为 {@code taken}，
     * 未打卡按计划时间与当前时刻在 {@code mediwise.reminder} 配置的提前/宽限窗口内判定为 {@code notYet}/{@code due}/{@code overdue}，并汇总逾期条数。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 今日看板聚合数据
     * @throws BizException 指定 targetUserId 但未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public DashboardResponse getDashboard(String userId, String targetUserId) {
        // 代查家人数据前先解析归属用户并校验家庭权限
        String ownerUserId = resolveOwnerUserId(userId, targetUserId);

        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();
        String nowTime = com.mediwise.common.util.ChinaTimeUtil.currentTimeString();

        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .eq(Reminder::getEnabled, true)
                        .and(w -> w.isNull(Reminder::getStartDate).or().le(Reminder::getStartDate, today))
                        .orderByAsc(Reminder::getTime));

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .eq(ReminderLog::getDate, today));

        // 按提醒 id 归集当日已打卡记录，用于优先判定 taken 状态
        Set<Long> takenReminderIds = logs.stream()
                .map(ReminderLog::getReminderId)
                .collect(Collectors.toSet());

        List<DashboardResponse.ReminderItem> reminderItems = new ArrayList<>();
        int overdueCount = 0;

        for (Reminder reminder : reminders) {
            // 首页与闹钟/统计保持同一口径：非当天应服（如周末的工作日计划）不展示也不计逾期
            if (!shouldRemindOnDate(reminder, today)) {
                continue;
            }
            String status;
            if (takenReminderIds.contains(reminder.getId())) {
                status = STATUS_TAKEN;
            } else {
                // 未打卡时按计划时间与当前时间的分钟差计算状态，逾期需计数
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

    /**
     * {@inheritDoc}
     * <p>实现：统计最近 7 天（含今天）内落在本周内各提醒按计划重复规则应服的天次与实际打卡条数，计算按时服药率（无计划时默认 100%）及风险分
     * （基准 100 分，按累计漏服、连续漏服天数与近 3 天漏服趋势扣分，详见 {@link #calculateRiskScore}）。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 近一周漏服统计结果
     * @throws BizException 指定 targetUserId 但未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public MissedStatsResponse getMissedStats(String userId, String targetUserId) {
        String ownerUserId = resolveOwnerUserId(userId, targetUserId);

        String weekStart = com.mediwise.common.util.ChinaTimeUtil.weekStartString();
        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();

        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .eq(Reminder::getEnabled, true)
                        .and(w -> w.isNull(Reminder::getStartDate).or().le(Reminder::getStartDate, today)));

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .ge(ReminderLog::getDate, weekStart)
                        .le(ReminderLog::getDate, today));

        int totalReminders = 0;
        int takenCount = 0;
        List<MissedStatsResponse.DayStat> dailyStats = new ArrayList<>();

        // 遍历最近 7 天，仅统计本周起始日（weekStart）及之后的日期
        for (int i = 0; i < 7; i++) {
            String date = com.mediwise.common.util.ChinaTimeUtil.todayPlusDays(i - 6);
            if (date.compareTo(weekStart) < 0) continue;

            // 按计划应服日期与重复规则累计当天应服次数
            int dayTotal = 0;
            for (Reminder reminder : reminders) {
                if (reminder.getStartDate() == null || reminder.getStartDate().compareTo(date) <= 0) {
                    if (shouldRemindOnDate(reminder, date)) {
                        dayTotal++;
                    }
                }
            }

            long dayTaken = logs.stream()
                    .filter(log -> log.getDate().equals(date))
                    .count();

            int takenForRate = Math.min(dayTotal, (int) dayTaken);
            totalReminders += dayTotal;
            takenCount += takenForRate;

            dailyStats.add(MissedStatsResponse.DayStat.builder()
                    .date(date)
                    .total(dayTotal)
                    .taken(takenForRate)
                    .missed(Math.max(0, dayTotal - (int) dayTaken))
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

    /**
     * {@inheritDoc}
     * <p>实现：复用低库存估算结果，封装阈值天数（{@code thresholdDays}）、低库存总条数（{@code count}）及前 5 条预览列表（{@code top}）。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 低库存摘要 Map
     * @throws BizException 指定 targetUserId 但未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public Map<String, Object> getLowStockSummary(String userId, String targetUserId) {
        List<Map<String, Object>> lowStock = getLowStock(userId, targetUserId);
        Map<String, Object> summary = new HashMap<>();
        summary.put("thresholdDays", reminderProperties.getLowStockDaysThreshold());
        summary.put("count", lowStock.size());
        // 首页摘要仅展示前 5 条低库存药品
        summary.put("top", lowStock.stream().limit(5).collect(Collectors.toList()));
        return summary;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅统计可量化（isQuantifiable=true）且总量文本非空的药品；剔除总量文本中的非数字与小数点字符后解析总余量，
     * 按各提醒单次剂量乘以重复频率权重累加日均用量；日均用量大于 0 且估算剩余天数向下取整后不超过配置阈值时纳入结果。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 低库存条目列表（含 id、name、totalAmountText、daysLeft）
     * @throws BizException 指定 targetUserId 但未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public List<Map<String, Object>> getLowStock(String userId, String targetUserId) {
        String ownerUserId = resolveOwnerUserId(userId, targetUserId);

        // 仅可量化库存的药品参与余量估算
        List<UserMedicine> medicines = userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>()
                        .eq(UserMedicine::getOwnerUserId, ownerUserId)
                        .eq(UserMedicine::getIsQuantifiable, true));

        List<Map<String, Object>> lowStock = new ArrayList<>();
        for (UserMedicine medicine : medicines) {
            if (medicine.getTotalAmountText() == null) continue;
            // 从总量描述中提取数值，非数字单位字符会被剔除
            double total = parseTotalAmount(medicine.getTotalAmountText());
            List<Reminder> reminders = reminderMapper.selectList(
                    new LambdaQueryWrapper<Reminder>()
                            .eq(Reminder::getUserMedicineId, medicine.getId())
                            .eq(Reminder::getEnabled, true));

            // 累加各提醒日均消耗量（单次剂量 × 频率权重），剂量格式异常的单条忽略
            double dailyUse = 0;
            for (Reminder r : reminders) {
                try {
                    double dose = Double.parseDouble(r.getDoseValue());
                    double weight = getFrequencyWeight(r);
                    dailyUse += dose * weight;
                } catch (Exception ignored) {}
            }

            // 日均用量大于 0 时向下取整估算剩余天数，与配置的低库存阈值比较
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

    /**
     * {@inheritDoc}
     * <p>实现：days 为 null 时使用配置的默认回溯天数（{@code historyDefaultDays}）；查询 [今天 - days, 今天] 区间内的打卡记录并按打卡时间倒序排列，
     * 关联提醒已删除时药品名称回退为空字符串。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @param days         回溯天数，null 时使用配置默认值
     * @return 历史打卡记录列表
     * @throws BizException 指定 targetUserId 但未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public List<Map<String, Object>> getHistory(String userId, String targetUserId, Integer days) {
        String ownerUserId = resolveOwnerUserId(userId, targetUserId);

        int d = days != null ? days : reminderProperties.getHistoryDefaultDays();
        String fromDate = com.mediwise.common.util.ChinaTimeUtil.todayPlusDays(-d);
        String today = com.mediwise.common.util.ChinaTimeUtil.todayString();

        List<ReminderLog> logs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getOwnerUserId, ownerUserId)
                        .ge(ReminderLog::getDate, fromDate)
                        .le(ReminderLog::getDate, today)
                        .orderByDesc(ReminderLog::getTakenAt));

        // 老日志若缺药名快照，批量一次回查关联提醒补齐（消除逐条 N+1 查询与删除提醒后药名空白）
        Set<Long> fallbackIds = logs.stream()
                .filter(l -> l.getMedicineName() == null || l.getMedicineName().isBlank())
                .map(ReminderLog::getReminderId).filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> fallbackNames = new HashMap<>();
        if (!fallbackIds.isEmpty()) {
            for (Reminder r : reminderMapper.selectBatchIds(fallbackIds)) {
                if (r != null) {
                    fallbackNames.put(r.getId(), r.getMedicineName());
                }
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (ReminderLog log : logs) {
            String name = log.getMedicineName() != null && !log.getMedicineName().isBlank()
                    ? log.getMedicineName() : fallbackNames.getOrDefault(log.getReminderId(), "");
            Map<String, Object> item = new HashMap<>();
            item.put("id", log.getId());
            item.put("reminderId", log.getReminderId());
            item.put("medicineName", name);
            item.put("time", log.getScheduleTime());
            item.put("date", log.getDate());
            item.put("takenAt", log.getTakenAt() != null ? log.getTakenAt().toString() : null);
            result.add(item);
        }
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅查询当前用户本人的周统计记录（不支持 targetUserId 代查），按周起始日期倒序排列。</p>
     *
     * @param userId 当前用户
     * @return 周统计实体列表
     */
    @Override
    public List<WeeklyMissedStat> getWeeklyStats(String userId) {
        return weeklyMissedStatMapper.selectList(
                new LambdaQueryWrapper<WeeklyMissedStat>()
                        .eq(WeeklyMissedStat::getOwnerUserId, userId)
                        .orderByDesc(WeeklyMissedStat::getWeekStart));
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接按主键查询，不校验归属权限；记录不存在时返回 null 而不抛异常，仅供管理端或内部使用。</p>
     *
     * @param id 统计主键
     * @return 周统计实体，不存在时为 null
     */
    @Override
    public WeeklyMissedStat getWeeklyStatById(String id) {
        return weeklyMissedStatMapper.selectById(id);
    }

    /**
     * {@inheritDoc}
     * <p>实现：校验记录存在且归属当前用户；ownerUserId 为 null 的历史数据不做归属拦截，非本人记录拒绝访问。</p>
     *
     * @param userId 当前用户
     * @param id     统计主键
     * @return 周统计实体
     * @throws BizException 统计记录不存在（STAT_NOT_FOUND）或非本人记录（PERMISSION_VIEW_STATS）时抛出
     */
    @Override
    public WeeklyMissedStat getWeeklyStatById(String userId, String id) {
        WeeklyMissedStat stat = weeklyMissedStatMapper.selectById(id);
        if (stat == null) {
            throw new BizException(STAT_NOT_FOUND);
        }
        String owner = stat.getOwnerUserId();
        // 归属用户非空时必须与当前登录用户一致
        if (owner != null && !owner.equals(userId)) {
            throw new BizException(PERMISSION_VIEW_STATS);
        }
        return stat;
    }

    /**
     * 解析数据归属用户：默认本人；查看家人时校验绑定关系。
     *
     * @param userId       当前登录用户
     * @param targetUserId 可选目标用户
     * @return 实际用于查询的 ownerUserId
     */
    private String resolveOwnerUserId(String userId, String targetUserId) {
        return familyService.resolveOwnerUserId(userId, targetUserId);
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
        // 早于提前打卡窗口为 notYet，处于提前至宽限窗口内为 due，超出宽限期为 overdue
        if (delta < -ahead) {
            return STATUS_NOT_YET;
        }
        if (delta <= grace) {
            return STATUS_DUE;
        }
        return STATUS_OVERDUE;
    }

    /**
     * 判断指定日期是否命中提醒的重复规则。
     *
     * @param reminder 提醒计划
     * @param date     日期字符串（yyyy-MM-dd）
     * @return true 表示当天需要提醒；everyday 恒为 true，weekday（兼容历史脏值 weekdays）仅周一至周五，custom 匹配 customWeekdays 中的 1-7
     */
    private boolean shouldRemindOnDate(Reminder reminder, String date) {
        int dayOfWeek = com.mediwise.common.util.ChinaTimeUtil.parseDate(date).getDayOfWeek().getValue();
        String mode = reminder.getRepeatMode() == null ? REPEAT_EVERYDAY : reminder.getRepeatMode().trim();
        return switch (mode) {
            case REPEAT_EVERYDAY -> true;
            case REPEAT_WEEKDAY, "weekdays" -> dayOfWeek <= 5;
            case REPEAT_CUSTOM -> {
                try {
                    if (reminder.getCustomWeekdays() != null) {
                        List<String> days = com.alibaba.fastjson2.JSON.parseArray(reminder.getCustomWeekdays(), String.class);
                        yield days != null && days.contains(String.valueOf(dayOfWeek));
                    }
                } catch (Exception ignore) {
                    // 非法 JSON 周几按当日不提醒处理
                }
                yield false;
            }
            default -> false;
        };
    }

    /**
     * 计算提醒重复模式对应的日均频率权重，用于折算低库存日均消耗量。
     *
     * @param reminder 提醒计划
     * @return 日均折算系数：每天 1.0、工作日 5/7、自定义为每周指定天数 / 7（customWeekdays 为 null 或未识别模式返回 0）
     */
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

    /**
     * 计算近一周服药依从得分（字段名 riskScore，以 100 分为基准扣减各项漏服罚分）。
     * <p>扣分规则：累计漏服每次扣 8 分（上限 40 分）；从最近一天向前连续漏服每天扣 8 分（上限 24 分）；近 3 天漏服每次扣 4 分（上限 12 分）。</p>
     *
     * @param missedCount 统计区间内漏服总次数
     * @param dailyStats  按日期升序排列的每日统计列表
     * @return 综合得分，最低 24 分
     */
    private int calculateRiskScore(int missedCount, List<MissedStatsResponse.DayStat> dailyStats) {
        int riskByMissed = Math.min(40, missedCount * 8);

        // 从最后一天倒序累计连续存在漏服的天数，遇到无漏服日即中断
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

    /**
     * 从总量描述文本中提取数字部分（剔除所有非数字与小数点的字符）。
     *
     * @param totalText 药品总量文本，如 {@code "30片"}
     * @return 解析出的数值，提取结果为空串时返回 0
     * @throws NumberFormatException 提取结果不是合法数字格式（如多个小数点）时抛出
     */
    private double parseTotalAmount(String totalText) {
        String numStr = totalText.replaceAll("[^0-9.]", "");
        return numStr.isEmpty() ? 0 : Double.parseDouble(numStr);
    }
}
