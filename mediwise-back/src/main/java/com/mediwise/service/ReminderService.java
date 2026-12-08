package com.mediwise.service;

import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.entity.Reminder;

import java.util.List;
import java.util.Map;

public interface ReminderService {
    List<Reminder> createPlan(String userId, CreateReminderPlanRequest request);
    List<Reminder> list(String userId, String targetUserId);
    Reminder getById(Long id);

    /** 带归属校验的查询：仅本人或已绑定家人可访问。 */
    Reminder getById(String userId, Long id);

    void delete(String userId, Long id);
    Map<String, Object> takeMedicine(String userId, TakeMedicineRequest request);
    List<Reminder> getByUserMedicineId(Long userMedicineId);

    /** 带归属校验：仅能查看本人或已绑定家人的药品提醒。 */
    List<Reminder> getByUserMedicineId(String userId, Long userMedicineId);
}
