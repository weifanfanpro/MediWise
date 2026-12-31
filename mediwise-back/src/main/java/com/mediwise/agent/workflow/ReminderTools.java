package com.mediwise.agent.workflow;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import com.mediwise.service.impl.ReminderServiceImpl;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.mediwise.common.constant.AppConstants.REPEAT_EVERYDAY;

/**
 * 用药提醒设置 Agent 可调用的工具集（LangChain4j {@link Tool}）。
 * <p>工具安全门禁（参考 LangChain4j / Agent 框架 Human-in-the-Loop 审批模式）：<b>只向模型暴露读操作与「提议生成确认卡」工具，
 * 绝不暴露直接写库或删除的 {@code createReminderPlan}/{@code deleteReminder} 工具</b>。真正的创建与删除只在用户通过确认卡或明确确认后
 * 由宿主状态机调用 {@link ReminderService} 执行，从结构上杜绝模型绕过确认直接改库。</p>
 *
 * @author mediwise
 * @date 2026/12/31
 */
@Slf4j
public class ReminderTools {

    /** 当前会话归属用户 id，所有查询、提议与加药均限制在该用户数据范围内。 */
    private final String userId;
    /** 药箱条目 Mapper，用于查询当前用户药箱列表与校验药箱归属。 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒 Mapper，用于查询启用中的提醒列表及校验提醒归属。 */
    private final ReminderMapper reminderMapper;
    /** 提醒领域服务（当前工具集只做读查询，写库由宿主确认状态机执行）。 */
    private final ReminderService reminderService;
    /** 工作流埋点服务，为 {@code null} 时跳过工具调用埋点。 */
    private final WorkflowTraceService traceService;
    /** 当前会话 id，用于埋点关联会话。 */
    private final Long sessionId;
    /** 药箱领域服务，用于将确认后的药品库药品加入用户药箱。 */
    private final com.mediwise.service.UserMedicineService userMedicineService;
    /** 药品名称索引服务，用于在加药前做精确匹配校验。 */
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;

    /**
     * 构造绑定当前用户与当前会话的工具实例。
     *
     * @param userId                   当前会话归属用户 id
     * @param userMedicineMapper       药箱条目 Mapper
     * @param reminderMapper           提醒 Mapper
     * @param reminderService          提醒领域服务（读查询使用）
     * @param traceService             工作流埋点服务，可为 {@code null}
     * @param sessionId                当前会话 id，用于埋点上报
     * @param userMedicineService      药箱领域服务
     * @param medicineNameIndexService 药品名称索引服务
     */
    public ReminderTools(String userId,
                         UserMedicineMapper userMedicineMapper,
                         ReminderMapper reminderMapper,
                         ReminderService reminderService,
                         WorkflowTraceService traceService,
                         Long sessionId,
                         com.mediwise.service.UserMedicineService userMedicineService,
                         com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService) {
        this.userId = userId;
        this.userMedicineMapper = userMedicineMapper;
        this.reminderMapper = reminderMapper;
        this.reminderService = reminderService;
        this.traceService = traceService;
        this.sessionId = sessionId;
        this.userMedicineService = userMedicineService;
        this.medicineNameIndexService = medicineNameIndexService;
    }

    /**
     * 将药品库药品加入当前用户药箱；未指定 libraryId 时仅在药名与库内商品名/通用名精确且唯一匹配时才允许自动入库。
     *
     * @param libraryId 药品库 id，可为 {@code null}
     * @param drugName  药品名称，{@code libraryId} 为空时用于精确检索，可为 {@code null}
     * @return 给模型阅读的结果文本：成功返回药名与药箱条目 id；多候选或无精确命中时返回候选列表要求先向用户确认
     */
    @Tool("将确认好的药品库药品加入当前用户药箱（已存在则返回已有条目）。仅在已确定具体药品（有 libraryId 或唯一精确药名）时调用；若返回多个候选药名，请先向用户确认是哪一盒药，切勿擅自加药")
    public String addMedicineFromLibrary(@P("药品库 id（可空，为空时按药名精确检索）") Long libraryId,
                                         @P("药品名称（需为用户确认的完整名称）") String drugName) {
        try {
            Long resolvedId = libraryId;
            if (resolvedId == null && drugName != null && !drugName.isBlank()) {
                String kw = drugName.trim();
                List<com.mediwise.entity.MedicineLibrary> found = medicineNameIndexService.search(kw, 5);
                Set<Long> exactIds = new LinkedHashSet<>();
                for (com.mediwise.entity.MedicineLibrary row : found) {
                    if (row == null || row.getId() == null) {
                        continue;
                    }
                    if ((row.getTradeName() != null && row.getTradeName().trim().equalsIgnoreCase(kw))
                            || (row.getGenericName() != null && row.getGenericName().trim().equalsIgnoreCase(kw))) {
                        exactIds.add(row.getId());
                    }
                }
                if (exactIds.size() == 1) {
                    resolvedId = exactIds.iterator().next();
                } else if (exactIds.isEmpty()) {
                    traceTool("addMedicineFromLibrary", false, "no exact match: " + drugName);
                    return "药库里没有精确匹配「" + kw + "」的药品，请让用户输入完整商品名（如「布洛芬缓释胶囊」）或先在药箱手动添加，不要自动猜测加入药箱";
                } else {
                    List<String> names = found.stream()
                            .filter(r -> r != null && exactIds.contains(r.getId()))
                            .map(r -> r.getTradeName() != null && !r.getTradeName().isBlank() ? r.getTradeName() : r.getGenericName())
                            .distinct().limit(5).collect(Collectors.toList());
                    return "「" + kw + "」对应多个相近药品（" + String.join("、", names) + "），请先让用户确认具体是哪一个后，再带确定的药品名称重试";
                }
            }
            if (resolvedId == null) {
                traceTool("addMedicineFromLibrary", false, "library not found: " + drugName);
                return "未找到对应药品，无法加入药箱";
            }
            var um = userMedicineService.addFromLibrary(userId, resolvedId);
            traceTool("addMedicineFromLibrary", true, "libraryId=" + resolvedId + ",userMedicineId=" + um.getId());
            return "已在药箱中（或已确认加入）：" + um.getName() + "（药箱条目 id=" + um.getId() + "）";
        } catch (Exception e) {
            traceTool("addMedicineFromLibrary", false, e.getMessage());
            return "加入药箱失败：" + e.getMessage();
        }
    }

    /**
     * 上报工具调用埋点；固定归属 {@code REMINDER_SETUP} 意图。
     *
     * @param toolName 工具名称
     * @param success  是否执行成功
     * @param detail   附加详情（关键参数或失败原因）
     */
    private void traceTool(String toolName, boolean success, String detail) {
        if (traceService != null) {
            traceService.tool(userId, sessionId, "REMINDER_SETUP", toolName, success, detail);
        }
    }

    /**
     * 查询当前用户药箱中的药品列表，供模型选择药箱条目 id。
     *
     * @return 元素格式为 {@code id:药品名称} 的列表；药箱为空时返回含引导文案的单元素列表
     */
    @Tool("查询当前用户药箱中的药品列表，返回格式为 「id:药品名称」；设置提醒前必须先确认药品在药箱中")
    public List<String> listMedicines() {
        List<UserMedicine> list = userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>().eq(UserMedicine::getOwnerUserId, userId));
        traceTool("listMedicines", true, list == null ? "0" : String.valueOf(list.size()));
        if (list == null || list.isEmpty()) {
            return List.of("药箱中暂无药品，请提供完整药品名，可确认后自动从药品库加入药箱");
        }
        return list.stream()
                .map(m -> m.getId() + ":" + m.getName())
                .collect(Collectors.toList());
    }

    /**
     * 生成提醒时间快捷选择卡片负载，不直接落库；支持每日 1~6 次频次。
     *
     * @param frequency    每日服药次数，空或小于 1 时按 3 次处理，最大支持每日 6 次预设
     * @param medicineName 药品名称，为 {@code null} 时写入空串
     * @return 以 {@code [[REMINDER_TIME_PICK]]} 为前缀、后接 JSON 字符串的协议文本
     */
    @Tool("当还需用户确定每日提醒时刻时，必须先调用本工具生成时间选择卡片；返回内容需原样作为最终回复，不要用纯文字让用户凭空输入时间")
    public String suggestReminderTimes(@P("每日服药次数") Integer frequency, @P("药品名称") String medicineName) {
        int freq = frequency == null || frequency < 1 ? 3 : Math.min(frequency, 6);
        List<String[]> presets = new ArrayList<>();
        if (freq == 1) {
            presets.add(new String[]{"每天 08:00", "08:00"});
            presets.add(new String[]{"每天 20:00", "20:00"});
            presets.add(new String[]{"每天 12:00", "12:00"});
        } else if (freq == 2) {
            presets.add(new String[]{"早 08:00 / 晚 20:00", "08:00,20:00"});
            presets.add(new String[]{"早 07:30 / 晚 18:30", "07:30,18:30"});
            presets.add(new String[]{"早 09:00 / 晚 21:00", "09:00,21:00"});
        } else if (freq == 3) {
            presets.add(new String[]{"早 07:30 / 午 12:30 / 晚 18:30", "07:30,12:30,18:30"});
            presets.add(new String[]{"早 08:00 / 午 13:00 / 晚 20:00", "08:00,13:00,20:00"});
            presets.add(new String[]{"早 09:00 / 午 14:00 / 晚 21:00", "09:00,14:00,21:00"});
        } else if (freq == 4) {
            presets.add(new String[]{"07:00 / 12:00 / 18:00 / 睡前 21:00", "07:00,12:00,18:00,21:00"});
            presets.add(new String[]{"08:00 / 12:30 / 18:30 / 睡前 21:30", "08:00,12:30,18:30,21:30"});
        } else if (freq == 5) {
            presets.add(new String[]{"07:00 / 10:00 / 14:00 / 18:00 / 22:00", "07:00,10:00,14:00,18:00,22:00"});
            presets.add(new String[]{"06:30 / 09:30 / 13:00 / 17:00 / 21:00", "06:30,09:30,13:00,17:00,21:00"});
        } else {
            presets.add(new String[]{"07:00 / 10:00 / 13:00 / 16:00 / 19:00 / 22:00", "07:00,10:00,13:00,16:00,19:00,22:00"});
        }
        List<Map<String, String>> options = new ArrayList<>();
        for (String[] p : presets) {
            Map<String, String> opt = new LinkedHashMap<>();
            opt.put("label", p[0]);
            opt.put("value", p[1]);
            options.add(opt);
        }
        Map<String, String> custom = new LinkedHashMap<>();
        custom.put("label", "其他时间（自己输入）");
        custom.put("value", "自定义时间");
        options.add(custom);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("medicineName", medicineName == null ? "" : medicineName);
        payload.put("frequency", freq);
        payload.put("options", options);
        return "[[REMINDER_TIME_PICK]]" + JSON.toJSONString(payload);
    }

    /**
     * 兼容 6 参数的非工具重载（不传 customWeekdays），供 Java 内部直接调用；模型工具入口见 7 参数版本。
     *
     * @return 协议 JSON 文本
     */
    public String proposeReminderPlan(Long userMedicineId, Integer frequency, List<String> times,
                                      String doseText, String repeatMode, String mealTiming) {
        return proposeReminderPlan(userMedicineId, frequency, times, doseText, repeatMode, mealTiming, null);
    }

    /**
     * 生成创建/修改提醒前的二次确认卡片负载（含真实药名与自定义周几参数），不直接落库。
     *
     * @param userMedicineId  药箱条目 id，必填且须属于当前用户
     * @param frequency       每日服药次数（服务端最终以去重后的有效时刻数为准）
     * @param times           每日提醒时刻列表，格式 {@code HH:mm}，必填且非空
     * @param doseText        单次剂量描述，如 1片、5ml，可空
     * @param repeatMode      重复模式：{@code everyday}/{@code weekday}/{@code custom}，空默认 {@code everyday}
     * @param mealTiming      餐时关系：{@code none}/{@code before}/{@code after}/{@code empty}，空默认 {@code none}
     * @param customWeekdays  自定义星期列表（元素 "1"~"7" 表示周一至周日；repeatMode=custom 时必填，其余传 null）
     * @return 以 {@code [[REMINDER_PLAN_CONFIRM]]} 为前缀的合法 JSON 协议文本；参数不合法时返回含中文 {@code error} 字段的协议文本
     */
    @Tool("参数齐全后必须调用本工具生成待确认计划卡片，让用户二次确认后才能创建；custom 模式必须把用户选的周几数组传入 customWeekdays。返回内容需原样作为最终回复，系统不会允许你直接创建提醒")
    public String proposeReminderPlan(@P("药箱条目 id（listMedicines 返回的 id 部分）") Long userMedicineId,
                                      @P("每日服药次数") Integer frequency,
                                      @P("每日提醒时刻列表，格式 HH:mm") List<String> times,
                                      @P("单次剂量描述，如 1片、5ml") String doseText,
                                      @P("重复模式：everyday/weekday/custom（weekday 为单数工作日）") String repeatMode,
                                      @P("餐时关系：none/before/after/empty") String mealTiming,
                                      @P("自定义星期数字列表，1=周一…7=周日，如 [\"1\",\"3\",\"5\"]；repeatMode=custom 时必填，其余情况传空") List<String> customWeekdays) {
        UserMedicine um = userMedicineId == null ? null : userMedicineMapper.selectById(userMedicineId);
        if (um == null || !userId.equals(um.getOwnerUserId())) {
            traceTool("proposeReminderPlan", false, "invalid userMedicineId=" + userMedicineId);
            return planError("未找到属于当前用户的药箱条目（id=" + userMedicineId + "），请先调用 listMedicines 确认正确的药箱条目 id");
        }

        List<String> cleanTimes;
        String mode;
        List<String> weeks;
        String meal;
        try {
            cleanTimes = ReminderServiceImpl.normalizeTimes(times);
            mode = ReminderServiceImpl.normalizeRepeatMode(repeatMode);
            weeks = ReminderServiceImpl.normalizeCustomWeekdays(customWeekdays, mode);
            meal = ReminderServiceImpl.normalizeMealTiming(mealTiming);
        } catch (BizException e) {
            traceTool("proposeReminderPlan", false, e.getMessage());
            return planError(e.getMessage() + "，请向用户确认后重新调用本工具");
        }

        CreateReminderPlanRequest request = new CreateReminderPlanRequest();
        request.setUserMedicineId(userMedicineId);
        request.setFrequency(cleanTimes.size());
        request.setTimes(cleanTimes);
        request.setDoseText(doseText == null ? "" : doseText.replaceAll("[\\r\\n]+", " ").trim());
        request.setRepeatMode(mode);
        request.setCustomWeekdays(weeks);
        request.setMealTiming(meal);

        String repeatText = switch (mode) {
            case "weekday" -> "工作日（周一至周五）";
            case "custom" -> "每周（周" + String.join("、", weeks) + "）";
            default -> "每天";
        };
        String mealText = switch (meal) {
            case "before" -> "餐前";
            case "after" -> "餐后";
            case "empty" -> "空腹";
            default -> "";
        };
        StringBuilder summary = new StringBuilder("「").append(um.getName()).append("」")
                .append(repeatText).append(" ").append(cleanTimes.size()).append(" 次，时间 ")
                .append(String.join("、", cleanTimes));
        if (!request.getDoseText().isBlank()) {
            summary.append("，每次 ").append(request.getDoseText());
        }
        if (!mealText.isEmpty()) {
            summary.append("，").append(mealText);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary.toString());
        payload.put("request", request);
        traceTool("proposeReminderPlan", true, "medicine=" + um.getName() + ",times=" + cleanTimes.size());
        return "[[REMINDER_PLAN_CONFIRM]]" + JSON.toJSONString(payload);
    }

    /**
     * 构造 {@code [[REMINDER_PLAN_CONFIRM]]} 协议的 error JSON，统一走 JSON 序列化避免转义破损。
     *
     * @param msg 中文错误说明
     * @return 协议文本
     */
    private String planError(String msg) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("error", msg);
        return "[[REMINDER_PLAN_CONFIRM]]" + JSON.toJSONString(m);
    }

    /**
     * 查询当前用户启用中的用药提醒列表。
     *
     * @return 元素为 {@code id=xx：药品名 时间 剂量（重复模式）} 的列表；无提醒时返回提示文案单元素列表
     */
    @Tool("查询当前用户已有的用药提醒列表（只含当前启用中的提醒）")
    public List<String> listReminders() {
        List<Reminder> list = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getOwnerUserId, userId)
                        .eq(Reminder::getEnabled, true)
                        .orderByAsc(Reminder::getTime));
        traceTool("listReminders", true, list == null ? "0" : String.valueOf(list.size()));
        if (list == null || list.isEmpty()) {
            return List.of("当前还没有用药提醒");
        }
        return list.stream()
                .map(r -> "id=" + r.getId() + "：" + r.getMedicineName() + " " + r.getTime()
                        + (r.getDoseText() == null || r.getDoseText().isBlank() ? "" : " " + r.getDoseText())
                        + "（" + r.getRepeatMode() + "）")
                .collect(Collectors.toList());
    }

    /**
     * 删除提醒前生成二次确认卡片负载，不执行删除；仅允许操作当前用户本人的启用中提醒。
     *
     * @param reminderId 提醒 id
     * @return 以 {@code [[REMINDER_DELETE_CONFIRM]]} 为前缀、含 {@code reminderId} 和 {@code summary} 的合法协议 JSON 文本
     */
    @Tool("删除提醒前必须调用本工具生成删除确认卡片；返回内容需原样作为最终回复。系统不会允许你直接删除提醒，只有用户确认后才由系统删除")
    public String proposeDeleteReminder(@P("提醒 id（listReminders 返回的 id）") Long reminderId) {
        Reminder reminder = reminderId == null ? null : reminderMapper.selectById(reminderId);
        if (reminder == null || !userId.equals(reminder.getOwnerUserId()) || Boolean.FALSE.equals(reminder.getEnabled())) {
            return "未找到对应提醒或已删除，请先调用 listReminders 确认提醒 id";
        }
        String summary = reminder.getMedicineName() + " " + reminder.getTime()
                + (reminder.getDoseText() == null || reminder.getDoseText().isBlank() ? "" : " " + reminder.getDoseText())
                + "（" + repeatLabel(reminder.getRepeatMode()) + "）";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reminderId", reminderId);
        payload.put("summary", summary);
        return "[[REMINDER_DELETE_CONFIRM]]" + JSON.toJSONString(payload);
    }

    /**
     * 将重复模式编码转为中文短标签。
     *
     * @param mode 重复模式编码
     * @return 中文标签
     */
    private String repeatLabel(String mode) {
        if ("weekday".equals(mode) || "weekdays".equals(mode)) {
            return "工作日";
        }
        if ("custom".equals(mode)) {
            return "自定义星期";
        }
        return "每天";
    }
}
