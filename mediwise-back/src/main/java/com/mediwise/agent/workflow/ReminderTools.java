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

    private final String userId;
    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;
    private final ReminderService reminderService;
    private final WorkflowTraceService traceService;
    private final Long sessionId;
    private final com.mediwise.service.UserMedicineService userMedicineService;
    private final com.mediwise.agent.workflow.service.MedicineNameIndexService medicineNameIndexService;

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

    @Tool("将药品库中的药品加入当前用户药箱（已存在则返回已有条目）。设置提醒时若药箱没有该药，直接调用本工具，不要让用户手动添加")
    public String addMedicineFromLibrary(@P("药品库 id（可空，为空时按药名检索）") Long libraryId,
                                         @P("药品名称（可选）") String drugName) {
        try {
            Long resolvedId = libraryId;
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

    /** 工具执行失败自动重试一次。 */
    private <T> T withRetry(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (Exception first) {
            return action.get();
        }
    }

    private void traceTool(String toolName, boolean success, String detail) {
        if (traceService != null) {
            traceService.tool(userId, sessionId, "REMINDER_SETUP", toolName, success, detail);
        }
    }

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

    @Tool("当还需用户确定每日提醒时刻时，必须先调用本工具生成时间选择卡片；返回内容需原样作为最终回复，不要用纯文字询问时间")
    public String suggestReminderTimes(@P("每日服药次数") Integer frequency, @P("药品名称") String medicineName) {
        int freq = frequency == null || frequency < 1 ? 3 : Math.min(frequency, 4);
        java.util.List<String[]> presets = new java.util.ArrayList<>();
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
        String summary = "药品（药箱id " + userMedicineId + "），每日 " + request.getFrequency()
                + " 次，提醒时间 " + String.join("、", request.getTimes())
                + (request.getDoseText() == null || request.getDoseText().isBlank()
                ? "" : "，每次 " + request.getDoseText())
                + "，重复规则 " + request.getRepeatMode()
                + ("none".equals(request.getMealTiming()) ? "" : "，餐时 " + request.getMealTiming());
        return "[[REMINDER_PLAN_CONFIRM]]{\"summary\":\"" + summary.replace("\"", "'")
                + "\",\"request\":" + JSON.toJSONString(request) + "}";
    }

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

    @Tool("删除提醒前必须先调用本工具生成删除确认卡片；返回内容需原样作为最终回复，不要直接调用 deleteReminder")
    public String proposeDeleteReminder(@P("提醒 id（listReminders 返回的 id）") Long reminderId) {
        Reminder reminder = reminderId == null ? null : reminderMapper.selectById(reminderId);
        if (reminder == null || !userId.equals(reminder.getOwnerUserId())) {
            return "未找到对应提醒，请先调用 listReminders 确认提醒 id";
        }
        String summary = reminder.getMedicineName() + " " + reminder.getTime()
                + (reminder.getDoseText() == null || reminder.getDoseText().isBlank() ? "" : " " + reminder.getDoseText())
                + "（" + reminder.getRepeatMode() + "）";
        return "[[REMINDER_DELETE_CONFIRM]]{\"reminderId\":" + reminderId
                + ",\"summary\":\"" + summary.replace("\"", "'") + "\"}";
    }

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
