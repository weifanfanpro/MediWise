package com.mediwise.agent.workflow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.ReminderService;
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

    public ReminderTools(String userId,
                         UserMedicineMapper userMedicineMapper,
                         ReminderMapper reminderMapper,
                         ReminderService reminderService) {
        this.userId = userId;
        this.userMedicineMapper = userMedicineMapper;
        this.reminderMapper = reminderMapper;
        this.reminderService = reminderService;
    }

    @Tool("查询当前用户药箱中的药品列表，返回格式为 「id:药品名称」；设置提醒前必须先确认药品在药箱中")
    public List<String> listMedicines() {
        List<UserMedicine> list = userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>().eq(UserMedicine::getOwnerUserId, userId));
        if (list == null || list.isEmpty()) {
            return List.of("药箱中暂无药品，请先到「扫药」或「药箱」添加药品");
        }
        return list.stream()
                .map(m -> m.getId() + ":" + m.getName())
                .collect(Collectors.toList());
    }

    @Tool("为药箱中的药品创建（覆盖旧计划）用药提醒。userMedicineId 来自 listMedicines，" +
            "times 为每日提醒时刻列表（HH:mm），frequency 为每日次数，repeatMode 只能是 everyday/weekdays/custom，" +
            "mealTiming 只能是 none/before/after/empty，doseText 为单次剂量描述（如 1片、5ml）")
    public String createReminderPlan(@P("药箱条目 id（listMedicines 返回的 id 部分）") Long userMedicineId,
                                     @P("每日服药次数") Integer frequency,
                                     @P("每日提醒时刻列表，格式 HH:mm") List<String> times,
                                     @P("单次剂量描述，如 1片、5ml") String doseText,
                                     @P("重复模式：everyday/weekdays/custom") String repeatMode,
                                     @P("餐时关系：none/before/after/empty") String mealTiming) {
        try {
            CreateReminderPlanRequest request = new CreateReminderPlanRequest();
            request.setUserMedicineId(userMedicineId);
            request.setFrequency(frequency == null || frequency < 1 ? Math.max(1, times == null ? 1 : times.size()) : frequency);
            request.setTimes(times);
            request.setDoseText(doseText == null ? "" : doseText);
            request.setRepeatMode(repeatMode == null || repeatMode.isBlank() ? REPEAT_EVERYDAY : repeatMode);
            request.setMealTiming(mealTiming == null || mealTiming.isBlank() ? "none" : mealTiming);
            var reminders = reminderService.createPlan(userId, request);
            return "提醒创建成功：" + reminders.stream()
                    .map(r -> r.getMedicineName() + " " + r.getTime() + (r.getDoseText() == null ? "" : " " + r.getDoseText()))
                    .collect(Collectors.joining("；"));
        } catch (Exception e) {
            log.warn("AI 创建提醒失败: {}", e.getMessage());
            return "创建提醒失败：" + e.getMessage();
        }
    }

    @Tool("查询当前用户已有的用药提醒列表")
    public List<String> listReminders() {
        List<Reminder> list = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>().eq(Reminder::getOwnerUserId, userId));
        if (list == null || list.isEmpty()) {
            return List.of("当前还没有用药提醒");
        }
        return list.stream()
                .map(r -> r.getMedicineName() + " " + r.getTime()
                        + (r.getDoseText() == null || r.getDoseText().isBlank() ? "" : " " + r.getDoseText())
                        + "（" + r.getRepeatMode() + "）")
                .collect(Collectors.toList());
    }
}
