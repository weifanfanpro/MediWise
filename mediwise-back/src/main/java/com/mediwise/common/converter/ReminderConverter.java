package com.mediwise.common.converter;

import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.entity.Reminder;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@link Reminder} 与 API DTO 转换。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public final class ReminderConverter {

    /** 工具类禁止实例化。 */
    private ReminderConverter() {
    }

    /**
     * 实体转出参。
     *
     * @param entity 提醒实体
     * @return 出参，entity 为 null 时返回 null
     */
    public static ReminderResponse fromEntity(Reminder entity) {
        if (entity == null) {
            return null;
        }
        ReminderResponse dto = new ReminderResponse();
        dto.setId(entity.getId());
        dto.setOwnerUserId(entity.getOwnerUserId());
        dto.setActorUserId(entity.getActorUserId());
        dto.setUserMedicineId(entity.getUserMedicineId());
        dto.setMedicineName(entity.getMedicineName());
        dto.setTime(entity.getTime());
        dto.setStartDate(entity.getStartDate());
        dto.setDoseValue(entity.getDoseValue());
        dto.setDoseUnit(entity.getDoseUnit());
        dto.setDoseText(entity.getDoseText());
        dto.setRepeatMode(entity.getRepeatMode());
        dto.setCustomWeekdays(entity.getCustomWeekdays());
        dto.setNotifyRing(entity.getNotifyRing());
        dto.setNotifyVibrate(entity.getNotifyVibrate());
        dto.setDailyFrequency(entity.getDailyFrequency());
        dto.setMealTiming(entity.getMealTiming());
        dto.setPlanId(entity.getPlanId());
        dto.setEnabled(entity.getEnabled());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCreatedAt(entity.getCreatedAt());
        return dto;
    }

    /**
     * 批量转换。
     *
     * @param entities 实体列表
     * @return DTO 列表
     */
    public static List<ReminderResponse> fromEntities(List<Reminder> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        return entities.stream().map(ReminderConverter::fromEntity).collect(Collectors.toList());
    }
}