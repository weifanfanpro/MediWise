package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.entity.Medicine;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.entity.Reminder;
import com.mediwise.entity.ReminderLog;
import com.mediwise.entity.UserMedicine;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.mapper.ReminderLogMapper;
import com.mediwise.mapper.ReminderMapper;
import com.mediwise.mapper.UserMedicineMapper;
import com.mediwise.service.FamilyService;
import com.mediwise.service.MedicineService;
import com.mediwise.service.UserMedicineService;
import com.mediwise.dto.response.UserMedicineDetailVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * {@inheritDoc}
 * <p>实现：药箱条目与关联药档的增删改查，删除时级联提醒与日志。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class UserMedicineServiceImpl implements UserMedicineService {

    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;
    private final ReminderLogMapper reminderLogMapper;
    private final FamilyService familyService;
    private final MedicineService medicineService;
    private final MedicineLibraryMapper medicineLibraryMapper;

    @Override
    @Transactional
    public UserMedicine addFromLibrary(String userId, Long libraryId) {
        MedicineLibrary lib = medicineLibraryMapper.selectById(libraryId);
        if (lib == null) {
            throw new BizException(LIBRARY_MEDICINE_NOT_FOUND);
        }
        AddMedicineRequest req = new AddMedicineRequest();
        req.setName(StringUtils.hasText(lib.getTradeName()) ? lib.getTradeName().trim() : lib.getGenericName());
        if (!StringUtils.hasText(req.getName())) {
            throw new BizException(MEDICINE_NAME_EMPTY);
        }
        req.setIndication(lib.getIndication());
        req.setDosageSummary(lib.getDosageSummary());
        req.setIsQuantifiable(lib.getIsQuantifiable());
        req.setDoseText(lib.getDoseText());
        req.setTotalAmountText(lib.getTotalAmountText());
        req.setUsageMethod(lib.getUsageMethod());
        req.setDailyFrequency(lib.getDailyFrequency());
        req.setMealTiming(lib.getMealTiming());
        req.setSuggestedSlots(lib.getSuggestedSlots());
        req.setWarnings(lib.getWarnings());
        req.setContraindications(lib.getContraindications());
        req.setRule(lib.getDosageSummary());
        return add(userId, req);
    }

    @Override
    @Transactional
    public UserMedicine add(String userId, AddMedicineRequest request) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, request.getTargetUserId());
        // 去重：同 owner + 同 medicineId 不重复创建
        if (request.getMedicineId() != null) {
            UserMedicine existing = userMedicineMapper.selectOne(
                    new LambdaQueryWrapper<UserMedicine>()
                            .eq(UserMedicine::getOwnerUserId, ownerUserId)
                            .eq(UserMedicine::getMedicineId, request.getMedicineId()));
            if (existing != null) {
                return existing;
            }
        }
        // medicineId 为空时按 name 去重
        if (request.getMedicineId() == null && request.getName() != null) {
            UserMedicine existing = userMedicineMapper.selectOne(
                    new LambdaQueryWrapper<UserMedicine>()
                            .eq(UserMedicine::getOwnerUserId, ownerUserId)
                            .eq(UserMedicine::getName, request.getName()));
            if (existing != null) {
                return existing;
            }
        }

        // 手动录入：先写入 medicines 全量档案，再挂到药箱
        Long medicineId = request.getMedicineId();
        if (medicineId == null) {
            Medicine archive = buildMedicineArchive(request);
            Medicine created = medicineService.create(archive);
            medicineId = created.getId();
        }

        UserMedicine medicine = new UserMedicine();
        medicine.setOwnerUserId(ownerUserId);
        medicine.setActorUserId(userId);
        medicine.setMedicineId(medicineId);
        medicine.setName(request.getName());
        medicine.setIsQuantifiable(request.getIsQuantifiable() != null && request.getIsQuantifiable());
        medicine.setDoseText(blankToEmpty(request.getDoseText()));
        medicine.setTotalAmountText(blankToNull(request.getTotalAmountText()));
        // 规则优先用户备注，否则回落到用量摘要
        String rule = blankToNull(request.getRule());
        if (rule == null) {
            rule = blankToNull(request.getDosageSummary());
        }
        medicine.setRule(rule != null ? rule : "请根据医生建议设置详细用药规则");
        medicine.setCreatedAt(LocalDateTime.now());
        medicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.insert(medicine);
        return medicine;
    }

    /**
     * 将手动录入请求映射为 medicines 表实体（空串视为未填）。
     */
    private Medicine buildMedicineArchive(AddMedicineRequest request) {
        Medicine medicine = new Medicine();
        medicine.setTradeName(request.getName());
        medicine.setIndication(blankToNull(request.getIndication()));
        medicine.setDosageSummary(blankToNull(request.getDosageSummary()));
        medicine.setIsQuantifiable(request.getIsQuantifiable() != null && request.getIsQuantifiable());
        medicine.setDoseText(blankToNull(request.getDoseText()));
        medicine.setTotalAmountText(blankToNull(request.getTotalAmountText()));
        medicine.setUsageMethod(blankToNull(request.getUsageMethod()));
        medicine.setDailyFrequency(request.getDailyFrequency());
        medicine.setMealTiming(blankToNull(request.getMealTiming()));
        medicine.setSuggestedSlots(blankToNull(request.getSuggestedSlots()));
        medicine.setWarnings(blankToNull(request.getWarnings()));
        medicine.setContraindications(blankToNull(request.getContraindications()));
        return medicine;
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static String blankToEmpty(String value) {
        return StringUtils.hasText(value) ? value.trim() : "";
    }

    @Override
    public List<UserMedicine> list(String userId, String targetUserId) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, targetUserId);
        return userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>()
                        .eq(UserMedicine::getOwnerUserId, ownerUserId)
                        .orderByDesc(UserMedicine::getCreatedAt));
    }

    @Override
    public UserMedicine getById(Long id) {
        UserMedicine medicine = userMedicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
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
    public UserMedicineDetailVO getDetail(String userId, Long id) {
        UserMedicine um = getById(userId, id);
        Medicine archive = null;
        if (um.getMedicineId() != null) {
            try {
                archive = medicineService.getEntityById(um.getMedicineId());
            } catch (BizException ignored) {
                // 药档缺失时仍返回药箱基础信息
            }
        }
        return toDetailVO(um, archive);
    }

    @Override
    @Transactional
    public UserMedicineDetailVO update(String userId, Long id, UpdateUserMedicineRequest request) {
        UserMedicine um = getById(id);
        if (!um.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_MODIFY_MEDICINE);
        }

        String name = request.getName().trim();
        boolean quantifiable = request.getIsQuantifiable() != null && request.getIsQuantifiable();
        String doseText = blankToEmpty(request.getDoseText());
        String totalAmount = quantifiable ? blankToNull(request.getTotalAmountText()) : null;
        String rule = blankToNull(request.getRule());
        if (rule == null) {
            rule = blankToNull(request.getDosageSummary());
        }
        if (rule == null) {
            rule = "请根据医生建议设置详细用药规则";
        }

        // 同步 / 补建 medicines 药档
        Medicine archivePayload = new Medicine();
        archivePayload.setTradeName(name);
        archivePayload.setIndication(blankToNull(request.getIndication()));
        archivePayload.setDosageSummary(blankToNull(request.getDosageSummary()));
        archivePayload.setIsQuantifiable(quantifiable);
        archivePayload.setDoseText(blankToNull(request.getDoseText()));
        archivePayload.setTotalAmountText(totalAmount);
        archivePayload.setUsageMethod(blankToNull(request.getUsageMethod()));
        archivePayload.setDailyFrequency(request.getDailyFrequency());
        archivePayload.setMealTiming(blankToNull(request.getMealTiming()));
        archivePayload.setSuggestedSlots(blankToNull(request.getSuggestedSlots()));
        archivePayload.setWarnings(blankToNull(request.getWarnings()));
        archivePayload.setContraindications(blankToNull(request.getContraindications()));

        Long medicineId = um.getMedicineId();
        Medicine archive;
        if (medicineId == null) {
            archive = medicineService.create(archivePayload);
            medicineId = archive.getId();
            um.setMedicineId(medicineId);
        } else {
            archivePayload.setId(medicineId);
            medicineService.updateEntity(archivePayload);
            archive = medicineService.getEntityById(medicineId);
        }

        um.setName(name);
        um.setIsQuantifiable(quantifiable);
        um.setDoseText(doseText);
        um.setTotalAmountText(totalAmount);
        um.setRule(rule);
        um.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.updateById(um);

        return toDetailVO(um, archive);
    }

    /** 聚合药箱条目与药档。药档字段优先，空则回落药箱字段。 */
    private UserMedicineDetailVO toDetailVO(UserMedicine um, Medicine archive) {
        return UserMedicineDetailVO.builder()
                .id(um.getId())
                .ownerUserId(um.getOwnerUserId())
                .medicineId(um.getMedicineId())
                .name(um.getName())
                .rule(um.getRule())
                .isQuantifiable(um.getIsQuantifiable())
                .doseText(firstNonBlank(archive != null ? archive.getDoseText() : null, um.getDoseText()))
                .totalAmountText(firstNonBlank(
                        archive != null ? archive.getTotalAmountText() : null,
                        um.getTotalAmountText()))
                .createdAt(um.getCreatedAt())
                .indication(archive != null ? archive.getIndication() : null)
                .dosageSummary(firstNonBlank(
                        archive != null ? archive.getDosageSummary() : null,
                        um.getRule()))
                .usageMethod(archive != null ? archive.getUsageMethod() : null)
                .dailyFrequency(archive != null ? archive.getDailyFrequency() : null)
                .mealTiming(archive != null ? archive.getMealTiming() : null)
                .suggestedSlots(archive != null ? archive.getSuggestedSlots() : null)
                .warnings(archive != null ? archive.getWarnings() : null)
                .contraindications(archive != null ? archive.getContraindications() : null)
                .build();
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary.trim();
        }
        if (StringUtils.hasText(fallback)) {
            return fallback.trim();
        }
        return null;
    }

    @Override
    @Transactional
    public void delete(String userId, Long id) {
        UserMedicine medicine = getById(id);
        if (!medicine.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_DELETE_MEDICINE);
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
