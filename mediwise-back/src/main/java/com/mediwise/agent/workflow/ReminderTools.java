package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
import com.alibaba.fastjson2.JSON;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.stream.Collectors;

import static com.mediwise.common.constant.AppConstants.REPEAT_EVERYDAY;

/**
 * 用药提醒设置 Agent 可调用的工具集（LangChain4j {@link Tool}）。
 * <p>每个对话请求创建实例，绑定当前 userId，保证工具内的数据归属正确。</p>
 *
 * @author mediwise
 * @date 2026/12/17
 */
@Slf4j
public class ReminderTools {

    /** 当前会话归属用户 id，所有查询、创建与删除均限制在该用户数据范围内。 */
    private final String userId;
    /** 药箱条目 Mapper，用于查询当前用户药箱列表。 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒 Mapper，用于查询提醒列表及按 id 查询提醒详情。 */
    private final ReminderMapper reminderMapper;
    /** 提醒领域服务，封装创建计划（覆盖旧计划）与删除提醒的校验和落库逻辑。 */
    private final ReminderService reminderService;
    /** 工作流埋点服务，为 {@code null} 时跳过工具调用埋点。 */
    private final WorkflowTraceService traceService;
    /** 当前会话 id，用于埋点关联会话。 */
    private final Long sessionId;
    /** 药箱领域服务，用于将药品库药品加入用户药箱。 */
    private final com.mediwise.service.UserMedicineService userMedicineService;
    /** 药品名称索引服务，在未传药品库 id 时按药名检索候选药品。 */
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;

    /**
     * 构造绑定当前用户与当前会话的工具实例。
     *
     * @param userId                   当前会话归属用户 id
     * @param userMedicineMapper       药箱条目 Mapper
     * @param reminderMapper           提醒 Mapper
     * @param reminderService          提醒领域服务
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
     * 将药品库药品加入当前用户药箱；药箱已存在同名/同条目药品时由底层服务返回已有条目。
     *
     * @param libraryId 药品库 id，可为 {@code null}
     * @param drugName  药品名称，{@code libraryId} 为空时用于索引检索，可为 {@code null}
     * @return 给模型阅读的结果文本：成功返回药名与药箱条目 id，未找到或异常返回失败原因文本（不抛异常给 Agent 循环）
     */
    @Tool("将药品库中的药品加入当前用户药箱（已存在则返回已有条目）。设置提醒时若药箱没有该药，直接调用本工具，不要让用户手动添加")
    public String addMedicineFromLibrary(@P("药品库 id（可空，为空时按药名检索）") Long libraryId,
                                         @P("药品名称（可选）") String drugName) {
        try {
            Long resolvedId = libraryId;
            // 未指定药品库 id 时按药名检索，取相关度最高的第 1 个结果兜底
            if (resolvedId == null && drugName != null) {
                var found = medicineNameIndexService.search(drugName, 1);
                if (!found.isEmpty()) {
                    resolvedId = found.get(0).getId();
                }
            }
            if (resolvedId == null) {
                traceTool("addMedicineFromLibrary", false, "library not found: " + drugName);
                return "未找到对应药品，无法加入药箱";
            }
            final Long targetId = resolvedId;
            var um = withRetry(() -> userMedicineService.addFromLibrary(userId, targetId));
            traceTool("addMedicineFromLibrary", true, "libraryId=" + targetId + ",userMedicineId=" + um.getId());
            return "已自动加入药箱：" + um.getName() + "（药箱条目 id=" + um.getId() + "）";
        } catch (Exception e) {
            traceTool("addMedicineFromLibrary", false, e.getMessage());
            return "加入药箱失败：" + e.getMessage();
        }
    }

    /**
     * 工具执行失败自动重试一次。
     *
     * @param <T>    返回结果类型
     * @param action 待执行动作
     * @return 首次或第二次执行成功后的返回值
     * @throws RuntimeException 首次与重试均失败时抛出第二次执行的异常
     */
    private <T> T withRetry(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (Exception first) {
            return action.get();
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
            return List.of("药箱中暂无药品，请先到「扫药」或「药箱」添加药品");
        }
        return list.stream()
                .map(m -> m.getId() + ":" + m.getName())
                .collect(Collectors.toList());
    }

    /**
     * 生成提醒时间快捷选择卡片负载，不直接落库。
     *
     * @param frequency    每日服药次数，空或小于 1 时按 3 次处理，最大按 4 次生成预设
     * @param medicineName 药品名称，为 {@code null} 时写入空串
     * @return 以 {@code [[REMINDER_TIME_PICK]]} 为前缀、后接 JSON 字符串的协议文本，含 {@code medicineName}、{@code frequency} 与 {@code options}（label/value，末项为自定义时间）
     */
    @Tool("当还需用户确定每日提醒时刻时，必须先调用本工具生成时间选择卡片；返回内容需原样作为最终回复，不要用纯文字询问时间")
    public String suggestReminderTimes(@P("每日服药次数") Integer frequency, @P("药品名称") String medicineName) {
        // 次数归一化到 1~4，缺省或非法值取常见的每日 3 次
        int freq = frequency == null || frequency < 1 ? 3 : Math.min(frequency, 4);
        java.util.List<String[]> presets = new java.util.ArrayList<>();
        // 按每日次数给出常用时段预设：第 1 个元素为展示文案，第 2 个为逗号分隔的 HH:mm 值
        if (freq == 1) {
            presets.add(new String[]{"每天 08:00", "08:00"});
            presets.add(new String[]{"每天 20:00", "20:00"});
        } else if (freq == 2) {
            presets.add(new String[]{"早 08:00 / 晚 20:00", "08:00,20:00"});
            presets.add(new String[]{"早 07:30 / 晚 18:30", "07:30,18:30"});
            presets.add(new String[]{"早 09:00 / 晚 21:00", "09:00,21:00"});
        } else if (freq == 3) {
            presets.add(new String[]{"早 07:30 / 午 12:30 / 晚 18:30", "07:30,12:30,18:30"});
            presets.add(new String[]{"早 08:00 / 午 13:00 / 晚 20:00", "08:00,13:00,20:00"});
            presets.add(new String[]{"早 09:00 / 午 14:00 / 晚 21:00", "09:00,14:00,21:00"});
        } else {
            presets.add(new String[]{"早 07:00 / 午 12:00 / 晚 18:00 / 睡前 21:00", "07:00,12:00,18:00,21:00"});
            presets.add(new String[]{"早 08:00 / 午 12:30 / 晚 18:30 / 睡前 21:30", "08:00,12:30,18:30,21:30"});
        }
        java.util.List<java.util.Map<String, String>> options = new java.util.ArrayList<>();
        for (String[] p : presets) {
            options.add(java.util.Map.of("label", p[0], "value", p[1]));
        }
        options.add(java.util.Map.of("label", "其他时间（自己输入）", "value", "自定义时间"));
        return "[[REMINDER_TIME_PICK]]" + JSON.toJSONString(java.util.Map.of(
                "medicineName", medicineName == null ? "" : medicineName,
                "frequency", freq,
                "options", options));
    }

    /**
     * 生成创建/修改提醒前的二次确认卡片负载，不直接落库。
     *
     * @param userMedicineId 药箱条目 id，必填
     * @param frequency      每日服药次数，可空（构建请求时按时间个数兜底）
     * @param times          每日提醒时刻列表，格式 {@code HH:mm}，必填且非空
     * @param doseText       单次剂量描述，如 1片、5ml，可空
     * @param repeatMode     重复模式：{@code everyday}/{@code weekdays}/{@code custom}，空则默认 {@code everyday}
     * @param mealTiming     餐时关系：{@code none}/{@code before}/{@code after}/{@code empty}，空则默认 {@code none}
     * @return 以 {@code [[REMINDER_PLAN_CONFIRM]]} 为前缀的协议 JSON 文本（含 {@code summary} 与 {@code request}）；参数缺失时返回带 {@code error} 字段的协议文本
     */
    @Tool("参数齐全后必须先调用本工具，让用户二次确认后才能创建提醒。返回内容需原样作为最终回复")
    public String proposeReminderPlan(@P("药箱条目 id（listMedicines 返回的 id 部分）") Long userMedicineId,
                                      @P("每日服药次数") Integer frequency,
                                      @P("每日提醒时刻列表，格式 HH:mm") List<String> times,
                                      @P("单次剂量描述，如 1片、5ml") String doseText,
                                      @P("重复模式：everyday/weekdays/custom") String repeatMode,
                                      @P("餐时关系：none/before/after/empty") String mealTiming) {
        if (userMedicineId == null || times == null || times.isEmpty()) {
            traceTool("proposeReminderPlan", false, "missing medicine/time");
            return "[[REMINDER_PLAN_CONFIRM]]{\"error\":\"药品或提醒时间不完整，请继续询问\"}";
        }
        traceTool("proposeReminderPlan", true, "medicineId=" + userMedicineId + ",times=" + times.size());
        CreateReminderPlanRequest request = buildRequest(userMedicineId, frequency, times,
                doseText, repeatMode, mealTiming);
        // 摘要中的双引号替换为单引号，避免破坏手工拼接的 JSON 字符串
        String summary = "药品（药箱id " + userMedicineId + "），每日 " + request.getFrequency()
                + " 次，提醒时间 " + String.join("、", request.getTimes())
                + (request.getDoseText() == null || request.getDoseText().isBlank()
                ? "" : "，每次 " + request.getDoseText())
                + "，重复规则 " + request.getRepeatMode()
                + ("none".equals(request.getMealTiming()) ? "" : "，餐时 " + request.getMealTiming());
        return "[[REMINDER_PLAN_CONFIRM]]{\"summary\":\"" + summary.replace("\"", "'")
                + "\",\"request\":" + JSON.toJSONString(request) + "}";
    }

    /**
     * 正式创建或修改当前用户的用药提醒计划；底层服务会覆盖该药箱条目已有的旧提醒及其打卡日志。
     *
     * @param userMedicineId 药箱条目 id（必须是当前用户药箱中的条目）
     * @param frequency      每日服药次数
     * @param times          每日提醒时刻列表，格式 {@code HH:mm}
     * @param doseText       单次剂量描述，可空
     * @param repeatMode     重复模式：{@code everyday}/{@code weekdays}/{@code custom}
     * @param mealTiming     餐时关系：{@code none}/{@code before}/{@code after}/{@code empty}
     * @return 成功时返回各条提醒「药品名 时间 剂量」汇总文本；失败时捕获异常并返回 {@code 创建提醒失败：原因} 文本
     */
    @Tool("仅在用户明确确认后调用：正式创建或修改用药提醒计划（会覆盖该药品旧计划）")
    public String createReminderPlan(@P("药箱条目 id（listMedicines 返回的 id 部分）") Long userMedicineId,
                                     @P("每日服药次数") Integer frequency,
                                     @P("每日提醒时刻列表，格式 HH:mm") List<String> times,
                                     @P("单次剂量描述，如 1片、5ml") String doseText,
                                     @P("重复模式：everyday/weekdays/custom") String repeatMode,
                                     @P("餐时关系：none/before/after/empty") String mealTiming) {
        CreateReminderPlanRequest request = buildRequest(userMedicineId, frequency, times,
                doseText, repeatMode, mealTiming);
        try {
            // createPlan 内部会校验药箱归属并清理旧提醒日志；失败自动重试一次后转为文本反馈给模型
            var reminders = withRetry(() -> reminderService.createPlan(userId, request));
            traceTool("createReminderPlan", true, "reminders=" + reminders.size());
            return "提醒创建成功：" + reminders.stream()
                    .map(r -> r.getMedicineName() + " " + r.getTime()
                            + (r.getDoseText() == null ? "" : " " + r.getDoseText()))
                    .collect(Collectors.joining("；"));
        } catch (Exception e) {
            log.warn("AI 创建提醒失败: {}", e.getMessage());
            traceTool("createReminderPlan", false, e.getMessage());
            return "创建提醒失败：" + e.getMessage();
        }
    }

    /**
     * 组装创建提醒计划请求并填充默认值。
     *
     * @param userMedicineId 药箱条目 id
     * @param frequency      每日服药次数，为空或小于 1 时取 {@code max(1, times.size())}
     * @param times          每日提醒时刻列表
     * @param doseText       单次剂量描述，{@code null} 转为空串
     * @param repeatMode     重复模式，空白时默认 {@code everyday}
     * @param mealTiming     餐时关系，空白时默认 {@code none}
     * @return 填充默认参数后的提醒计划请求
     */
    private CreateReminderPlanRequest buildRequest(Long userMedicineId,
                                                   Integer frequency,
                                                   List<String> times,
                                                   String doseText,
                                                   String repeatMode,
                                                   String mealTiming) {
        CreateReminderPlanRequest request = new CreateReminderPlanRequest();
        request.setUserMedicineId(userMedicineId);
        request.setFrequency(frequency == null || frequency < 1 ? Math.max(1, times.size()) : frequency);
        request.setTimes(times);
        request.setDoseText(doseText == null ? "" : doseText);
        request.setRepeatMode(repeatMode == null || repeatMode.isBlank() ? REPEAT_EVERYDAY : repeatMode);
        request.setMealTiming(mealTiming == null || mealTiming.isBlank() ? "none" : mealTiming);
        return request;
    }

    /**
     * 查询当前用户已有的用药提醒列表。
     *
     * @return 元素为 {@code id=xx：药品名 时间 剂量（重复模式）} 的列表；无提醒时返回提示文案单元素列表
     */
    @Tool("查询当前用户已有的用药提醒列表")
    public List<String> listReminders() {
        List<Reminder> list = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>().eq(Reminder::getOwnerUserId, userId));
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
     * 删除提醒前生成二次确认卡片负载，不执行删除；仅允许操作当前用户本人的提醒。
     *
     * @param reminderId 提醒 id
     * @return 以 {@code [[REMINDER_DELETE_CONFIRM]]} 为前缀、含 {@code reminderId} 和 {@code summary} 的协议文本；提醒不存在或不属于当前用户时返回提示文本
     */
    @Tool("删除提醒前必须先调用本工具生成删除确认卡片；返回内容需原样作为最终回复，不要直接调用 deleteReminder")
    public String proposeDeleteReminder(@P("提醒 id（listReminders 返回的 id）") Long reminderId) {
        Reminder reminder = reminderId == null ? null : reminderMapper.selectById(reminderId);
        // 归属校验：防止越权为其他用户生成删除确认卡片
        if (reminder == null || !userId.equals(reminder.getOwnerUserId())) {
            return "未找到对应提醒，请先调用 listReminders 确认提醒 id";
        }
        String summary = reminder.getMedicineName() + " " + reminder.getTime()
                + (reminder.getDoseText() == null || reminder.getDoseText().isBlank() ? "" : " " + reminder.getDoseText())
                + "（" + reminder.getRepeatMode() + "）";
        return "[[REMINDER_DELETE_CONFIRM]]{\"reminderId\":" + reminderId
                + ",\"summary\":\"" + summary.replace("\"", "'") + "\"}";
    }

    /**
     * 正式删除指定提醒及其打卡日志，仅供确认流程调用。
     *
     * @param reminderId 提醒 id
     * @return 成功返回 {@code 提醒已删除（id=xx）}；失败捕获异常并返回 {@code 删除提醒失败：原因}（底层会校验提醒归属当前用户）
     */
    @Tool("仅在用户通过删除确认卡片明确确认后，由系统调用；Agent 不要直接调用")
    public String deleteReminder(@P("提醒 id（listReminders 返回的 id）") Long reminderId) {
        try {
            withRetry(() -> {
                reminderService.delete(userId, reminderId);
                return null;
            });
            traceTool("deleteReminder", true, "reminderId=" + reminderId);
            return "提醒已删除（id=" + reminderId + "）";
        } catch (Exception e) {
            log.warn("AI 删除提醒失败: {}", e.getMessage());
            traceTool("deleteReminder", false, e.getMessage());
            return "删除提醒失败：" + e.getMessage();
        }
    }
}
