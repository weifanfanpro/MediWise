package com.mediwise.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ChinaTimeUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.ReminderProperties;
import com.mediwise.common.converter.ReminderConverter;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.*;
import com.mediwise.mapper.*;
import com.mediwise.service.FamilyService;
import com.mediwise.service.PointsService;
import com.mediwise.service.ReminderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

import static com.mediwise.common.constant.AppConstants.*;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * {@inheritDoc}
 * <p>实现：提醒计划与服药日志落库，打卡时联动积分与家庭代管可见性。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReminderServiceImpl implements ReminderService {

    private final ReminderMapper reminderMapper;
    private final ReminderLogMapper reminderLogMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final UserMedicineMapper medicineMapper;
    private final FamilyService familyService;
    private final PointsService pointsService;
    private final UserMapper userMapper;
    private final RedisUtil redisUtil;
    private final ReminderProperties reminderProperties;

    @Override
    @Transactional
    public List<ReminderResponse> createPlan(String userId, CreateReminderPlanRequest request) {
        UserMedicine userMedicine = userMedicineMapper.selectById(request.getUserMedicineId());
        if (userMedicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
        }
        if (!userMedicine.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_OPERATE_MEDICINE);
        }

        // 先取旧提醒 id 清日志，再删提醒本身（顺序反了会导致旧 id 查不到）
        List<Reminder> oldReminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, request.getUserMedicineId()));
        for (Reminder old : oldReminders) {
            reminderLogMapper.delete(
                    new LambdaQueryWrapper<ReminderLog>()
                            .eq(ReminderLog::getReminderId, old.getId()));
        }
        reminderMapper.delete(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, request.getUserMedicineId()));

        String planId = "plan_" + request.getUserMedicineId() + "_" + System.currentTimeMillis();
        String today = ChinaTimeUtil.todayString();
        String nowTime = ChinaTimeUtil.currentTimeString();
        String tomorrow = ChinaTimeUtil.todayPlusDays(1);
        List<Reminder> reminders = new ArrayList<>();

        for (String time : request.getTimes()) {
            Reminder reminder = new Reminder();
            reminder.setOwnerUserId(userId);
            reminder.setActorUserId(userId);
            reminder.setUserMedicineId(request.getUserMedicineId());
            reminder.setMedicineName(userMedicine.getName());
            reminder.setTime(time);
            reminder.setStartDate(ChinaTimeUtil.isAfter(nowTime, time) ? tomorrow : today);
            reminder.setDoseValue(request.getDoseValue() != null ? request.getDoseValue() : "1");
            reminder.setDoseUnit(request.getDoseUnit() != null ? request.getDoseUnit() : "次");
            reminder.setDoseText(request.getDoseText() != null ? request.getDoseText() : "");
            reminder.setRepeatMode(request.getRepeatMode() != null ? request.getRepeatMode() : REPEAT_EVERYDAY);
            if (request.getCustomWeekdays() != null) {
                reminder.setCustomWeekdays(JSON.toJSONString(request.getCustomWeekdays()));
            }
            reminder.setNotifyRing(false);
            reminder.setNotifyVibrate(true);
            reminder.setDailyFrequency(request.getFrequency());
            reminder.setMealTiming(request.getMealTiming() != null ? request.getMealTiming() : MEAL_NONE);
            reminder.setPlanId(planId);
            reminder.setCreatedAt(LocalDateTime.now());
            reminderMapper.insert(reminder);
            reminders.add(reminder);
        }

        String rule = buildRuleSummary(request);
        userMedicine.setRule(rule);
        userMedicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.updateById(userMedicine);

        return ReminderConverter.fromEntities(reminders);
    }

    @Override
    public List<ReminderResponse> list(String userId, String targetUserId) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, targetUserId);
        return ReminderConverter.fromEntities(reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .orderByAsc(Reminder::getTime)));
    }

    @Override
    public ReminderResponse getById(String userId, Long id) {
        Reminder reminder = requireReminder(id);
        String owner = reminder.getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            familyService.ensureAccepted(userId, owner);
        }
        return ReminderConverter.fromEntity(reminder);
    }

    private Reminder requireReminder(Long id) {
        Reminder reminder = reminderMapper.selectById(id);
        if (reminder == null) {
            throw new BizException(REMINDER_NOT_FOUND);
        }
        return reminder;
    }

    @Override
    @Transactional
    public void delete(String userId, Long id) {
        Reminder reminder = requireReminder(id);
        if (!reminder.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_DELETE_REMINDER);
        }
        reminderLogMapper.delete(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getReminderId, id));
        reminderMapper.deleteById(id);
    }

    @Override
    @Transactional
    public Map<String, Object> takeMedicine(String userId, TakeMedicineRequest request) {
        Reminder reminder = requireReminder(request.getReminderId());
        if (!reminder.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_OPERATE_REMINDER);
        }

        String today = ChinaTimeUtil.todayString();
        String date = request.getDate() == null ? today : request.getDate().trim();
        if (!today.equals(date)) {
            throw new BizException(CHECKIN_TODAY_ONLY);
        }

        ReminderLog existing = reminderLogMapper.selectOne(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getReminderId, request.getReminderId())
                        .eq(ReminderLog::getDate, date)
                        .eq(ReminderLog::getOwnerUserId, userId));
        if (existing != null) {
            Map<String, Object> result = new HashMap<>();
            result.put("ok", true);
            result.put("pointsDelta", 0);
            UserPointsWallet wallet = pointsService.getWallet(userId);
            result.put("pointsBalance", wallet.getPointsBalance());
            return result;
        }

        // 打卡窗口：计划时刻前后各 N 分钟；闹钟仍准点，与窗口独立
        assertWithinCheckInWindow(reminder.getTime());

        ReminderLog reminderLog = new ReminderLog();
        reminderLog.setReminderId(request.getReminderId());
        reminderLog.setDate(date);
        reminderLog.setOwnerUserId(userId);
        reminderLog.setActorUserId(userId);
        reminderLog.setTakenAt(LocalDateTime.now());
        reminderLogMapper.insert(reminderLog);

        UserMedicine userMedicine = userMedicineMapper.selectById(reminder.getUserMedicineId());
        if (userMedicine != null && userMedicine.getIsQuantifiable() && userMedicine.getTotalAmountText() != null) {
            try {
                String doseText = reminder.getDoseValue();
                double dose = Double.parseDouble(doseText);
                String totalText = userMedicine.getTotalAmountText();
                double total = parseTotalAmount(totalText);
                total -= dose;
                if (total < 0) total = 0;
                userMedicine.setTotalAmountText(formatTotalAmount(total, totalText));
                userMedicine.setUpdatedAt(LocalDateTime.now());
                userMedicineMapper.updateById(userMedicine);
            } catch (Exception e) {
                log.warn("余量扣减失败: {}", e.getMessage());
            }
        }

        pointsService.addPoints(userId, TAKE_MEDICINE_POINTS, "takeMedicine", String.valueOf(request.getReminderId()));

        Map<String, Object> result = new HashMap<>();
        result.put("ok", true);
        result.put("pointsDelta", TAKE_MEDICINE_POINTS);
        UserPointsWallet wallet = pointsService.getWallet(userId);
        result.put("pointsBalance", wallet.getPointsBalance());
        return result;
    }

    @Override
    public List<ReminderResponse> getByUserMedicineId(String userId, Long userMedicineId) {
        List<Reminder> all = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, userMedicineId));
        if (all.isEmpty()) {
            return ReminderConverter.fromEntities(all);
        }
        String owner = all.get(0).getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            familyService.ensureAccepted(userId, owner);
        }
        return ReminderConverter.fromEntities(all);
    }

    private String buildRuleSummary(CreateReminderPlanRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append("每日").append(request.getFrequency()).append("次");
        if (request.getTimes() != null) {
            sb.append("，时间：").append(String.join("/", request.getTimes()));
        }
        if (request.getDoseText() != null) {
            sb.append("，").append(request.getDoseText());
        }
        if (request.getMealTiming() != null && !MEAL_NONE.equals(request.getMealTiming())) {
            sb.append("，").append(MEAL_BEFORE.equals(request.getMealTiming()) ? "餐前" : "餐后");
        }
        return sb.toString();
    }

    /**
     * 校验是否在可打卡窗口内：计划时刻前后各 N 分钟。
     * delta = 当前相对计划时刻的分钟差（负=未到点，正=已过点）。
     */
    private void assertWithinCheckInWindow(String reminderTime) {
        if (reminderTime == null || reminderTime.isBlank()) {
            throw new BizException(REMINDER_TIME_INVALID);
        }
        String nowTime = ChinaTimeUtil.currentTimeString();
        long delta = ChinaTimeUtil.minutesBetween(reminderTime.trim(), nowTime);
        int ahead = Math.max(0, reminderProperties.getDueAheadMinutes());
        int grace = Math.max(0, reminderProperties.getOverdueAfterMinutes());
        if (delta < -ahead) {
            throw new BizException(String.format(CHECKIN_NOT_DUE_TEMPLATE, reminderTime.trim(), ahead));
        }
        if (delta > grace) {
            throw new BizException(CHECKIN_OVERDUE);
        }
    }

    private double parseTotalAmount(String totalText) {
        String numStr = totalText.replaceAll("[^0-9.]", "");
        return numStr.isEmpty() ? 0 : Double.parseDouble(numStr);
    }

    private String formatTotalAmount(double amount, String originalText) {
        String unit = originalText.replaceAll("[0-9.]", "");
        return (int) amount + unit;
    }
}
