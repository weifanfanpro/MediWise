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
 * 用药提醒计划与服药打卡服务实现。
 * <p>实现：提醒计划与服药日志落库，打卡时联动积分与家庭代管可见性。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReminderServiceImpl implements ReminderService {

    /** 提醒计划表数据访问器。 */
    private final ReminderMapper reminderMapper;
    /** 服药打卡日志表数据访问器。 */
    private final ReminderLogMapper reminderLogMapper;
    /** 用户药箱条目数据访问器，用于读取余量与可量化标记。 */
    private final UserMedicineMapper userMedicineMapper;
    /** 用户药箱 Mapper 的重复注入字段（历史保留，当前代码未使用）。 */
    private final UserMedicineMapper medicineMapper;
    /** 家庭关系服务，用于代管/代查权限解析与校验。 */
    private final FamilyService familyService;
    /** 积分服务，打卡成功后发放积分并查询余额。 */
    private final PointsService pointsService;
    /** 用户表数据访问器（预留依赖，当前未直接使用）。 */
    private final UserMapper userMapper;
    /** Redis 工具（预留依赖，当前未直接使用）。 */
    private final RedisUtil redisUtil;
    /** 提醒打卡窗口配置（提前打卡分钟数、超时宽限分钟数）。 */
    private final ReminderProperties reminderProperties;

    /**
     * {@inheritDoc}
     * <p>实现：校验药箱条目存在且归本人所有（不支持直接代家人创建）；在事务内先删旧提醒的打卡日志再删旧提醒（覆盖式重建），
     * 按 times 每个时间点插入一条提醒，并同步药箱条目的规则摘要 rule。当日已过时刻的首次开始日期顺延到明天，否则为今天。</p>
     * <p>权限与副作用：仅允许药箱 owner 本人操作；删除历史提醒及其全部打卡日志，新增提醒并更新 user_medicines.rule。</p>
     * @throws BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）或非本人药箱（{@code PERMISSION_OPERATE_MEDICINE}）时抛出
     */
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

        // 同一次提交的多个时间点共享同一 planId，便于按计划分组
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
            // 今日计划时刻已过则 startDate 从明天开始，避免补出过期提醒
            reminder.setStartDate(ChinaTimeUtil.isAfter(nowTime, time) ? tomorrow : today);
            reminder.setDoseValue(request.getDoseValue() != null ? request.getDoseValue() : "1");
            reminder.setDoseUnit(request.getDoseUnit() != null ? request.getDoseUnit() : "次");
            reminder.setDoseText(request.getDoseText() != null ? request.getDoseText() : "");
            reminder.setRepeatMode(request.getRepeatMode() != null ? request.getRepeatMode() : REPEAT_EVERYDAY);
            if (request.getCustomWeekdays() != null) {
                reminder.setCustomWeekdays(JSON.toJSONString(request.getCustomWeekdays()));
            }
            // 默认关闭响铃、开启震动
            reminder.setNotifyRing(false);
            reminder.setNotifyVibrate(true);
            reminder.setDailyFrequency(request.getFrequency());
            reminder.setMealTiming(request.getMealTiming() != null ? request.getMealTiming() : MEAL_NONE);
            reminder.setPlanId(planId);
            reminder.setCreatedAt(LocalDateTime.now());
            reminderMapper.insert(reminder);
            reminders.add(reminder);
        }

        // 回写药箱列表页展示用的规则摘要
        String rule = buildRuleSummary(request);
        userMedicine.setRule(rule);
        userMedicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.updateById(userMedicine);

        return ReminderConverter.fromEntities(reminders);
    }

    /**
     * {@inheritDoc}
     * <p>实现：通过家庭服务解析实际归属用户（代查家人时校验已绑定关系），按提醒时间升序返回该归属用户全部提醒。</p>
     * @throws BizException 目标用户非本人且非已绑定家人时由家庭服务抛出
     */
    @Override
    public List<ReminderResponse> list(String userId, String targetUserId) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, targetUserId);
        return ReminderConverter.fromEntities(reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .orderByAsc(Reminder::getTime)));
    }

    /**
     * {@inheritDoc}
     * <p>实现：加载提醒后，非本人且 owner 非空时需通过已绑定家人校验（只读权限，家人可查看）。</p>
     * @throws BizException 提醒不存在（{@code REMINDER_NOT_FOUND}）或无家庭代管查看权限时抛出
     */
    @Override
    public ReminderResponse getById(String userId, Long id) {
        Reminder reminder = requireReminder(id);
        String owner = reminder.getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            familyService.ensureAccepted(userId, owner);
        }
        return ReminderConverter.fromEntity(reminder);
    }

    /**
     * 按主键加载提醒实体，不存在时抛出业务异常。
     *
     * @param id 提醒主键
     * @return 提醒实体
     * @throws BizException 提醒不存在（{@code REMINDER_NOT_FOUND}）时抛出
     */
    private Reminder requireReminder(Long id) {
        Reminder reminder = reminderMapper.selectById(id);
        if (reminder == null) {
            throw new BizException(REMINDER_NOT_FOUND);
        }
        return reminder;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅允许提醒 owner 本人删除（家人不可代删），事务内先删除关联打卡日志再删除提醒。</p>
     * @throws BizException 提醒不存在或无删除权限（{@code PERMISSION_DELETE_REMINDER}）时抛出
     */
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

    /**
     * {@inheritDoc}
     * <p>实现：仅允许 owner 本人打卡且仅限中国时区当天；同一提醒同日已有打卡记录时幂等返回（pointsDelta=0，不重复加积分与扣库存），
     * 未打卡则校验处于计划时刻前后允许窗口内后写入打卡日志，尝试扣减药箱余量（解析失败仅记日志不影响打卡），
     * 最后发放 {@code TAKE_MEDICINE_POINTS}（1 分）积分并返回最新余额。</p>
     * @throws BizException 提醒不存在、非本人提醒（{@code PERMISSION_OPERATE_REMINDER}）、非今日打卡（{@code CHECKIN_TODAY_ONLY}）、提醒时间非法或不在打卡时间窗口内时抛出
     */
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

        // 幂等防重：同一提醒、日期、归属用户已有日志则直接返回当前积分余额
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

        // 可量化药品按单次剂量扣减药箱余量，最低扣到 0；余量文本解析失败降级为仅记 warn 日志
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

        // 打卡积分与打卡记录处于同一事务，积分变更失败会一并回滚
        pointsService.addPoints(userId, TAKE_MEDICINE_POINTS, "takeMedicine", String.valueOf(request.getReminderId()));

        Map<String, Object> result = new HashMap<>();
        result.put("ok", true);
        result.put("pointsDelta", TAKE_MEDICINE_POINTS);
        UserPointsWallet wallet = pointsService.getWallet(userId);
        result.put("pointsBalance", wallet.getPointsBalance());
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>实现：按药箱条目 id 查询全部提醒；列表非空且首条提醒的 owner 非本人时，校验是否已绑定家人。空列表直接返回空。</p>
     * @throws BizException 非本人药箱且未建立已接受的家庭绑定关系时抛出
     */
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

    /**
     * 拼接药箱条目上的用药规则摘要文本（如“每日2次，时间：08:00/20:00，1片，餐前”）。
     *
     * @param request 提醒计划创建请求
     * @return 中文规则摘要
     */
    private String buildRuleSummary(CreateReminderPlanRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append("每日").append(request.getFrequency()).append("次");
        if (request.getTimes() != null) {
            sb.append("，时间：").append(String.join("/", request.getTimes()));
        }
        if (request.getDoseText() != null) {
            sb.append("，").append(request.getDoseText());
        }
        // 就餐时机为非 none 时附加中文说明（before 显示餐前，其余非 none 值显示餐后）
        if (request.getMealTiming() != null && !MEAL_NONE.equals(request.getMealTiming())) {
            sb.append("，").append(MEAL_BEFORE.equals(request.getMealTiming()) ? "餐前" : "餐后");
        }
        return sb.toString();
    }

    /**
     * 校验是否在可打卡窗口内：计划时刻前 ahead 分钟至计划时刻后 grace 分钟（参数取配置并下限保护为 0）。
     * delta = 当前相对计划时刻的分钟差（负=未到点，正=已过点）。
     *
     * @param reminderTime 计划提醒时间（HH:mm）
     * @throws BizException 时间为空（{@code REMINDER_TIME_INVALID}）、早于可打卡起点（{@code CHECKIN_NOT_DUE_TEMPLATE}）或超过宽限（{@code CHECKIN_OVERDUE}）时抛出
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

    /**
     * 从余量文本（如“30片”）中提取数字部分解析为数值。
     *
     * @param totalText 余量文本
     * @return 解析出的数值，无数字字符时为 0
     */
    private double parseTotalAmount(String totalText) {
        String numStr = totalText.replaceAll("[^0-9.]", "");
        return numStr.isEmpty() ? 0 : Double.parseDouble(numStr);
    }

    /**
     * 将扣减后的余量格式化为整数拼接原单位（如 27 + “片” -> “27片”）。
     *
     * @param amount      扣减后余量数值
     * @param originalText 原余量文本（用于提取非数字单位）
     * @return 格式化后的余量字符串
     */
    private String formatTotalAmount(double amount, String originalText) {
        String unit = originalText.replaceAll("[0-9.]", "");
        return (int) amount + unit;
    }
}
