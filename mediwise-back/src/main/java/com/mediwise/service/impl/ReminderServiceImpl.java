package com.mediwise.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.converter.ReminderConverter;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ChinaTimeUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.config.ReminderProperties;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

import static com.mediwise.common.constant.AppConstants.*;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 用药提醒计划与服药打卡服务实现。
 * <p>计划行按稳定时刻槽位差量维护（参考 Quartz rescheduleJob 原地重排而非删历史）：改期复用原提醒 id，移除时刻软停用；
 * 打卡日志作为独立事件流水保留快照（药品名/时刻/剂量）与槽位键 slotKey，防重与积分幂等不依赖易变的自增提醒 id。</p>
 *
 * @author mediwise
 * @date 2026/12/31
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

    /** 合法时刻格式：H:mm 或 HH:mm（小时 0~23、分钟 0~59，在解析时校验范围） */
    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d{1,2}):(\\d{2})$");

    /**
     * 规范化重复模式编码：兼容模型偶发的复数 {@code weekdays} 归一为 {@code weekday}，非法值抛出中文业务异常。
     *
     * @param raw 原始重复模式（可空，空默认 everyday）
     * @return 标准编码 {@code everyday}/{@code weekday}/{@code custom}
     */
    public static String normalizeRepeatMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return REPEAT_EVERYDAY;
        }
        String mode = raw.trim();
        if ("weekdays".equalsIgnoreCase(mode)) {
            return REPEAT_WEEKDAY;
        }
        if (REPEAT_EVERYDAY.equals(mode) || REPEAT_WEEKDAY.equals(mode) || REPEAT_CUSTOM.equals(mode)) {
            return mode;
        }
        throw new BizException("不支持的重复模式：" + raw + "（可选 everyday 每天、weekday 工作日、custom 自定义星期）");
    }

    /**
     * 规范化餐时关系编码并限制在 none/before/after/empty 白名单内。
     *
     * @param raw 原始餐时编码（可空，空默认 none）
     * @return 标准餐时编码
     */
    public static String normalizeMealTiming(String raw) {
        if (raw == null || raw.isBlank()) {
            return MEAL_NONE;
        }
        String m = raw.trim();
        if (MEAL_NONE.equals(m) || MEAL_BEFORE.equals(m) || MEAL_AFTER.equals(m) || MEAL_EMPTY.equals(m)) {
            return m;
        }
        throw new BizException("不支持的餐时关系：" + raw + "（可选 none/before/after/empty）");
    }

    /**
     * 规范化自定义星期列表：接受 "1"~"7" 或中文星期词，去重排序为数字字符串列表。
     * <p>repeatMode 为 custom 时结果必须非空；非 custom 时统一返回 null，避免非自定义计划残留周几数据。</p>
     *
     * @param rawList   原始周几字符串列表
     * @param repeatMode 已标准化的重复模式
     * @return 排序后的 "1"~"7" 列表；非 custom 时返回 null
     */
    public static List<String> normalizeCustomWeekdays(List<String> rawList, String repeatMode) {
        if (!REPEAT_CUSTOM.equals(repeatMode)) {
            return null;
        }
        Set<Integer> days = new TreeSet<>();
        if (rawList != null) {
            for (String s : rawList) {
                Integer d = parseWeekday(s);
                if (d != null) {
                    days.add(d);
                }
            }
        }
        if (days.isEmpty()) {
            throw new BizException("自定义星期提醒请至少选择一天（周一到周日）");
        }
        List<String> result = new ArrayList<>();
        for (Integer d : days) {
            result.add(String.valueOf(d));
        }
        return result;
    }

    /**
     * 规范化提醒时刻列表：校验 HH:mm 合法性、去重并按时间升序排序，空列表直接拒绝（绝不静默清空计划）。
     *
     * @param rawTimes 原始时刻列表
     * @return 非空、去重升序后的 {@code HH:mm} 列表
     */
    public static List<String> normalizeTimes(List<String> rawTimes) {
        if (rawTimes == null || rawTimes.isEmpty()) {
            throw new BizException("提醒时间不能为空，请至少设置一个服药时间点");
        }
        Set<String> distinct = new TreeSet<>();
        for (String raw : rawTimes) {
            if (raw == null || raw.isBlank()) {
                throw new BizException("提醒时间格式无效，请使用 HH:mm（如 08:00）");
            }
            String t = raw.trim();
            var m = TIME_PATTERN.matcher(t);
            if (!m.matches()) {
                throw new BizException("提醒时间「" + t + "」格式无效，请使用 HH:mm（如 08:00、19:30）");
            }
            int hour = Integer.parseInt(m.group(1));
            int minute = Integer.parseInt(m.group(2));
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                throw new BizException("提醒时间「" + t + "」超出有效范围（00:00~23:59）");
            }
            distinct.add(String.format("%02d:%02d", hour, minute));
        }
        return new ArrayList<>(distinct);
    }

    /**
     * 解析星期文本为 ISO 星期值（1=周一 … 7=周日），兼容数字字符串和常见中文星期写法。
     *
     * @param raw 原始星期文本
     * @return 1~7 整数；无法识别返回 null
     */
    private static Integer parseWeekday(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (s.matches("[1-7]")) {
            return Integer.valueOf(s);
        }
        return switch (s) {
            case "周一", "星期一", "礼拜一", "一" -> 1;
            case "周二", "星期二", "礼拜二", "二" -> 2;
            case "周三", "星期三", "礼拜三", "三" -> 3;
            case "周四", "星期四", "礼拜四", "四" -> 4;
            case "周五", "星期五", "礼拜五", "五" -> 5;
            case "周六", "星期六", "礼拜六", "六" -> 6;
            case "周日", "周天", "星期日", "星期天", "礼拜天", "礼拜日", "日", "天" -> 7;
            default -> null;
        };
    }

    /**
     * 规范化剂量数值字符串，保证打卡扣余量可解析。
     *
     * @param raw 原始剂量数值
     * @return 合法正数数字字符串；空或非法时回退默认 "1"
     */
    private static String normalizeDoseValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return "1";
        }
        String s = raw.trim();
        if (s.matches("\\d+(\\.\\d+)?")) {
            try {
                if (Double.parseDouble(s) > 0) {
                    return s;
                }
            } catch (NumberFormatException ignore) {
                // 走默认值
            }
        }
        return "1";
    }

    /**
     * {@inheritDoc}
     * <p>实现：先完成全部参数合法性校验（失败直接抛异常，绝不触碰旧计划）；随后按时刻做 diff：
     * 已有时刻原地更新并复用原 id 与 startDate，新时刻插入，移除时刻软停用（enabled=false），全程不删打卡日志。</p>
     */
    @Override
    @Transactional
    public List<ReminderResponse> createPlan(String userId, CreateReminderPlanRequest request) {
        if (request == null || request.getUserMedicineId() == null) {
            throw new BizException(USER_MEDICINE_ID_REQUIRED);
        }
        UserMedicine userMedicine = userMedicineMapper.selectById(request.getUserMedicineId());
        if (userMedicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
        }
        if (!userId.equals(userMedicine.getOwnerUserId())) {
            throw new BizException(PERMISSION_OPERATE_MEDICINE);
        }

        // 写操作前先完成全部校验与规范化：任何非法参数都在删除/修改之前失败，事务内旧计划原封不动
        List<String> cleanTimes = normalizeTimes(request.getTimes());
        String repeatMode = normalizeRepeatMode(request.getRepeatMode());
        List<String> customWeekdays = normalizeCustomWeekdays(request.getCustomWeekdays(), repeatMode);
        String mealTiming = normalizeMealTiming(request.getMealTiming());
        String customWeekdaysJson = customWeekdays == null ? null : JSON.toJSONString(customWeekdays);
        int dailyFrequency = cleanTimes.size();
        String doseValue = normalizeDoseValue(request.getDoseValue());
        String doseUnit = StringUtils.hasText(request.getDoseUnit()) ? request.getDoseUnit().trim() : "次";
        String doseText = request.getDoseText() == null ? "" : request.getDoseText().trim();

        List<Reminder> oldRows = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>().eq(Reminder::getUserMedicineId, request.getUserMedicineId()));
        if (oldRows == null) {
            oldRows = List.of();
        }

        // 以时刻为稳定槽位索引旧行，其余同槽位重复旧行自动落入未复用集合被软停用
        Map<String, Reminder> oldByTime = new LinkedHashMap<>();
        for (Reminder old : oldRows) {
            if (old != null && StringUtils.hasText(old.getTime())) {
                oldByTime.putIfAbsent(old.getTime().trim(), old);
            }
        }

        String planId = oldRows.stream()
                .filter(r -> r != null && StringUtils.hasText(r.getPlanId()))
                .map(Reminder::getPlanId).findFirst()
                .orElse("plan_" + request.getUserMedicineId() + "_" + System.currentTimeMillis());

        String today = ChinaTimeUtil.todayString();
        String nowTime = ChinaTimeUtil.currentTimeString();
        LocalDateTime now = LocalDateTime.now();
        List<Reminder> saved = new ArrayList<>();
        Set<Reminder> reusedRows = Collections.newSetFromMap(new IdentityHashMap<>());

        for (String time : cleanTimes) {
            Reminder existing = oldByTime.get(time);
            if (existing != null) {
                // 原地重排：复用原行对象与主键，已有生效起始日与提醒方式开关保留
                reusedRows.add(existing);
                if (!StringUtils.hasText(existing.getStartDate())) {
                    existing.setStartDate(computeStartDate(time, today, nowTime));
                }
                existing.setNotifyRing(existing.getNotifyRing() != null ? existing.getNotifyRing() : false);
                existing.setNotifyVibrate(existing.getNotifyVibrate() != null ? existing.getNotifyVibrate() : true);
                if (existing.getCreatedAt() == null) {
                    existing.setCreatedAt(now);
                }
            } else {
                existing = new Reminder();
                existing.setStartDate(computeStartDate(time, today, nowTime));
                existing.setNotifyRing(false);
                existing.setNotifyVibrate(true);
                existing.setCreatedAt(now);
            }
            existing.setOwnerUserId(userId);
            existing.setActorUserId(userId);
            existing.setUserMedicineId(request.getUserMedicineId());
            existing.setMedicineName(userMedicine.getName());
            existing.setTime(time);
            existing.setDoseValue(doseValue);
            existing.setDoseUnit(doseUnit);
            existing.setDoseText(doseText);
            existing.setRepeatMode(repeatMode);
            existing.setCustomWeekdays(customWeekdaysJson);
            existing.setDailyFrequency(dailyFrequency);
            existing.setMealTiming(mealTiming);
            existing.setPlanId(planId);
            existing.setEnabled(true);
            existing.setUpdatedAt(now);
            if (reusedRows.contains(existing)) {
                reminderMapper.updateById(existing);
            } else {
                reminderMapper.insert(existing);
            }
            saved.add(existing);
        }

        // 本次计划已不包含的旧槽位行做软停用，保留行引用与打卡历史
        Set<Reminder> processed = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Reminder old : oldRows) {
            if (old == null || !processed.add(old)) {
                continue;
            }
            if (!reusedRows.contains(old) && !Boolean.FALSE.equals(old.getEnabled())) {
                old.setEnabled(false);
                old.setUpdatedAt(now);
                reminderMapper.updateById(old);
            }
        }

        CreateReminderPlanRequest summaryReq = new CreateReminderPlanRequest();
        summaryReq.setUserMedicineId(request.getUserMedicineId());
        summaryReq.setTimes(cleanTimes);
        summaryReq.setFrequency(dailyFrequency);
        summaryReq.setDoseText(doseText);
        summaryReq.setRepeatMode(repeatMode);
        summaryReq.setCustomWeekdays(customWeekdays);
        summaryReq.setMealTiming(mealTiming);
        userMedicine.setRule(buildRuleSummary(summaryReq));
        userMedicine.setUpdatedAt(now);
        userMedicineMapper.updateById(userMedicine);

        return ReminderConverter.fromEntities(saved);
    }



    /**
     * 计算新提醒的首次生效日期：当前时间（Asia/Shanghai）晚于该时刻则顺延到明天，否则今天。
     *
     * @param time    计划时刻 HH:mm
     * @param today   今天日期
     * @param nowTime 当前时刻 HH:mm
     * @return yyyy-MM-dd 日期字符串
     */
    private String computeStartDate(String time, String today, String nowTime) {
        return ChinaTimeUtil.isAfter(nowTime, time) ? ChinaTimeUtil.todayPlusDays(1) : today;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅查询 {@code enabled=true} 的启用提醒并按 time 升序返回，家人代查仍走 resolveOwnerUserId 权限解析。</p>
     */
    @Override
    public List<ReminderResponse> list(String userId, String targetUserId) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, targetUserId);
        return ReminderConverter.fromEntities(reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, ownerUserId)
                        .eq(Reminder::getEnabled, true)
                        .orderByAsc(Reminder::getTime)));
    }

    /**
     * {@inheritDoc}
     * <p>实现：加载提醒后，非本人且 owner 非空时需通过已绑定家人校验（只读权限，家人可查看）。</p>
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
        if (id == null) {
            throw new BizException(REMINDER_NOT_FOUND);
        }
        Reminder reminder = reminderMapper.selectById(id);
        if (reminder == null) {
            throw new BizException(REMINDER_NOT_FOUND);
        }
        return reminder;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅提醒 owner 本人可操作；改为软停用（{@code enabled=false}）而非物理删除，<b>绝不删除打卡日志</b>，重复删除幂等成功。</p>
     */
    @Override
    @Transactional
    public void delete(String userId, Long id) {
        Reminder reminder = requireReminder(id);
        if (!userId.equals(reminder.getOwnerUserId())) {
            throw new BizException(PERMISSION_DELETE_REMINDER);
        }
        if (!Boolean.FALSE.equals(reminder.getEnabled())) {
            reminder.setEnabled(false);
            reminder.setUpdatedAt(LocalDateTime.now());
            reminderMapper.updateById(reminder);
        }
    }

    /**
     * {@inheritDoc}
     * <p>实现：按稳定槽位键 {@code slotKey}（药箱+计划时刻）与日期判重，配合数据库 {@code uk_log_slot} 唯一索引防并发双打卡；
     * 写入药名/时刻/剂量快照使历史独立于提醒行生命周期；同一事务内发积分并传带日期槽位的 refId 供积分服务二次幂等。</p>
     */
    @Override
    @Transactional
    public Map<String, Object> takeMedicine(String userId, TakeMedicineRequest request) {
        Reminder reminder = requireReminder(request.getReminderId());
        if (!userId.equals(reminder.getOwnerUserId())) {
            throw new BizException(PERMISSION_OPERATE_REMINDER);
        }
        if (Boolean.FALSE.equals(reminder.getEnabled())) {
            throw new BizException("该提醒已取消或停用，无需打卡");
        }

        String today = ChinaTimeUtil.todayString();
        String date = request.getDate() == null ? today : request.getDate().trim();
        if (!today.equals(date)) {
            throw new BizException(CHECKIN_TODAY_ONLY);
        }

        String time = reminder.getTime() == null ? "" : reminder.getTime().trim();
        String slotKey = (reminder.getUserMedicineId() != null ? "u" + reminder.getUserMedicineId() : "r" + reminder.getId())
                + "_" + time;

        // 同时兼容按新槽位键或老 reminder_id 维度查当日已打卡记录（改期/新 id 后同槽位同样防重）
        List<ReminderLog> existingLogs = reminderLogMapper.selectList(
                new LambdaQueryWrapper<ReminderLog>()
                        .eq(ReminderLog::getDate, date)
                        .eq(ReminderLog::getOwnerUserId, userId)
                        .and(w -> w.eq(ReminderLog::getSlotKey, slotKey)
                                .or().eq(ReminderLog::getReminderId, reminder.getId())));
        if (existingLogs != null && !existingLogs.isEmpty()) {
            return buildTakeResult(userId, 0);
        }

        assertWithinCheckInWindow(time);

        ReminderLog reminderLog = new ReminderLog();
        reminderLog.setReminderId(reminder.getId());
        reminderLog.setDate(date);
        reminderLog.setOwnerUserId(userId);
        reminderLog.setActorUserId(userId);
        reminderLog.setUserMedicineId(reminder.getUserMedicineId());
        reminderLog.setMedicineName(reminder.getMedicineName());
        reminderLog.setScheduleTime(time);
        reminderLog.setDoseText(reminder.getDoseText());
        reminderLog.setDoseValue(reminder.getDoseValue());
        reminderLog.setDoseUnit(reminder.getDoseUnit());
        reminderLog.setSlotKey(slotKey);
        reminderLog.setTakenAt(LocalDateTime.now());
        try {
            reminderLogMapper.insert(reminderLog);
        } catch (DuplicateKeyException dup) {
            // 并发请求撞 uk_log_slot 唯一索引：数据库层已保证只落一条，后到的直接按已打卡幂等返回且不发积分
            return buildTakeResult(userId, 0);
        }

        UserMedicine userMedicine = reminder.getUserMedicineId() == null ? null
                : userMedicineMapper.selectById(reminder.getUserMedicineId());
        if (userMedicine != null && Boolean.TRUE.equals(userMedicine.getIsQuantifiable())
                && userMedicine.getTotalAmountText() != null) {
            try {
                double dose = Double.parseDouble(reminder.getDoseValue() == null ? "1" : reminder.getDoseValue());
                String totalText = userMedicine.getTotalAmountText();
                double total = parseTotalAmount(totalText) - dose;
                userMedicine.setTotalAmountText(formatTotalAmount(Math.max(0, total), totalText));
                userMedicine.setUpdatedAt(LocalDateTime.now());
                userMedicineMapper.updateById(userMedicine);
            } catch (Exception e) {
                log.warn("余量扣减失败: {}", e.getMessage());
            }
        }

        // 打卡积分与打卡日志同事务提交，refId 使用稳定槽位+日期串供 PointsService 二次幂等
        pointsService.addPoints(userId, TAKE_MEDICINE_POINTS, "takeMedicine", slotKey + ":" + date);
        return buildTakeResult(userId, TAKE_MEDICINE_POINTS);
    }

    /**
     * 构造打卡结果返回 Map 并读取最新积分余额。
     *
     * @param userId       用户 id
     * @param pointsDelta  本次发放积分增量（0 表示重复打卡未加分）
     * @return 打卡响应 Map
     */
    private Map<String, Object> buildTakeResult(String userId, int pointsDelta) {
        Map<String, Object> result = new HashMap<>();
        result.put("ok", true);
        result.put("pointsDelta", pointsDelta);
        UserPointsWallet wallet = pointsService.getWallet(userId);
        result.put("pointsBalance", wallet != null ? wallet.getPointsBalance() : 0);
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅查询药箱下 {@code enabled=true} 的启用提醒并校验家人查看权限。</p>
     */
    @Override
    public List<ReminderResponse> getByUserMedicineId(String userId, Long userMedicineId) {
        List<Reminder> active = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, userMedicineId)
                        .eq(Reminder::getEnabled, true));
        if (active == null || active.isEmpty()) {
            return ReminderConverter.fromEntities(List.of());
        }
        String owner = active.get(0).getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            familyService.ensureAccepted(userId, owner);
        }
        return ReminderConverter.fromEntities(active);
    }

    /**
     * 拼接药箱条目上的用药规则摘要文本（含真实药名无关，按频次、重复规则、时刻、剂量与餐时展示）。
     *
     * @param request 已规范化的提醒计划创建请求
     * @return 中文规则摘要
     */
    private String buildRuleSummary(CreateReminderPlanRequest request) {
        StringBuilder sb = new StringBuilder();
        String mode = request.getRepeatMode();
        String repeatLabel = REPEAT_WEEKDAY.equals(mode) ? "每个工作日" : REPEAT_CUSTOM.equals(mode) ? "每周自定义日" : "每日";
        sb.append(repeatLabel).append(request.getFrequency()).append("次");
        if (request.getTimes() != null && !request.getTimes().isEmpty()) {
            sb.append("，时间：").append(String.join("/", request.getTimes()));
        }
        if (request.getCustomWeekdays() != null && !request.getCustomWeekdays().isEmpty()) {
            sb.append("（周").append(String.join("、", request.getCustomWeekdays())).append("）");
        }
        if (request.getDoseText() != null && !request.getDoseText().isBlank()) {
            sb.append("，").append(request.getDoseText().trim());
        }
        if (request.getMealTiming() != null && !MEAL_NONE.equals(request.getMealTiming())) {
            String label = switch (request.getMealTiming()) {
                case "before" -> "餐前";
                case "after" -> "餐后";
                case "empty" -> "空腹";
                default -> "";
            };
            if (!label.isEmpty()) {
                sb.append("，").append(label);
            }
        }
        return sb.toString();
    }

    /**
     * 校验是否在可打卡窗口内：计划时刻前 ahead 分钟至计划时刻后 grace 分钟。
     *
     * @param reminderTime 计划提醒时间（HH:mm）
     * @throws BizException 时间无效、早于可打卡起点或超过宽限时抛出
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
     * 从余量文本中提取数字部分解析为数值。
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
     * @param amount       扣减后余量数值
     * @param originalText 原余量文本（用于提取非数字单位）
     * @return 格式化后的余量字符串
     */
    private String formatTotalAmount(double amount, String originalText) {
        String unit = originalText.replaceAll("[0-9.]", "");
        return (int) amount + unit;
    }
}
