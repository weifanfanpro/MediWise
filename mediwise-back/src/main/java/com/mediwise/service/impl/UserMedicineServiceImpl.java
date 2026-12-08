package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.ReminderLog;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.ReminderLogMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.FamilyService;
import com.mediwise.service.UserMedicineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserMedicineServiceImpl implements UserMedicineService {

    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;
    private final ReminderLogMapper reminderLogMapper;
    private final FamilyService familyService;

    @Override
    public UserMedicine add(String userId, AddMedicineRequest request) {
        // 去重：同 owner + 同 medicineId 不重复创建
        if (request.getMedicineId() != null) {
            UserMedicine existing = userMedicineMapper.selectOne(
                    new LambdaQueryWrapper<UserMedicine>()
                            .eq(UserMedicine::getOwnerUserId, userId)
                            .eq(UserMedicine::getMedicineId, request.getMedicineId()));
            if (existing != null) return existing;
        }
        // medicineId 为空时按 name 去重
        if (request.getMedicineId() == null && request.getName() != null) {
            UserMedicine existing = userMedicineMapper.selectOne(
                    new LambdaQueryWrapper<UserMedicine>()
                            .eq(UserMedicine::getOwnerUserId, userId)
                            .eq(UserMedicine::getName, request.getName()));
            if (existing != null) return existing;
        }

        UserMedicine medicine = new UserMedicine();
        medicine.setOwnerUserId(userId);
        medicine.setActorUserId(userId);
        medicine.setMedicineId(request.getMedicineId());
        medicine.setName(request.getName());
        medicine.setIsQuantifiable(request.getIsQuantifiable() != null ? request.getIsQuantifiable() : false);
        medicine.setDoseText(request.getDoseText() != null ? request.getDoseText() : "");
        medicine.setTotalAmountText(request.getTotalAmountText());
        medicine.setRule(request.getRule() != null ? request.getRule() : "请根据医生建议设置详细用药规则");
        medicine.setCreatedAt(LocalDateTime.now());
        medicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.insert(medicine);
        return medicine;
    }

    @Override
    public List<UserMedicine> list(String userId, String targetUserId) {
        String ownerUserId = targetUserId != null ? targetUserId : userId;
        if (targetUserId != null && !targetUserId.equals(userId)) {
            familyService.ensureAccepted(userId, targetUserId);
        }
        return userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>()
                        .eq(UserMedicine::getOwnerUserId, ownerUserId)
                        .orderByDesc(UserMedicine::getCreatedAt));
    }

    @Override
    public UserMedicine getById(Long id) {
        UserMedicine medicine = userMedicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException("药品不存在");
        }
        return medicine;
    }

    @Override
    public UserMedicine getById(String userId, Long id) {
        UserMedicine medicine = getById(id);
        String owner = medicine.getOwnerUserId();
        if (owner != null && !owner.equals(userId)) {
            // 非本人：校验是否为已绑定家人
            familyService.ensureAccepted(userId, owner);
        }
        return medicine;
    }

    @Override
    public void update(String userId, Long id, Map<String, Object> fields) {
        UserMedicine medicine = getById(id);
        if (!medicine.getOwnerUserId().equals(userId)) {
            throw new BizException("无权修改此药品");
        }
        if (fields.containsKey("isQuantifiable")) {
            medicine.setIsQuantifiable((Boolean) fields.get("isQuantifiable"));
        }
        if (fields.containsKey("doseText")) {
            medicine.setDoseText((String) fields.get("doseText"));
        }
        if (fields.containsKey("totalAmountText")) {
            medicine.setTotalAmountText((String) fields.get("totalAmountText"));
        }
        if (fields.containsKey("rule")) {
            medicine.setRule((String) fields.get("rule"));
        }
        medicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.updateById(medicine);
    }

    @Override
    @Transactional
    public void delete(String userId, Long id) {
        UserMedicine medicine = getById(id);
        if (!medicine.getOwnerUserId().equals(userId)) {
            throw new BizException("无权删除此药品");
        }

        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, id));
        for (Reminder reminder : reminders) {
            reminderLogMapper.delete(
                    new LambdaQueryWrapper<ReminderLog>()
                            .eq(ReminderLog::getReminderId, reminder.getId()));
        }
        reminderMapper.delete(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, id));
        userMedicineMapper.deleteById(id);
    }
}
