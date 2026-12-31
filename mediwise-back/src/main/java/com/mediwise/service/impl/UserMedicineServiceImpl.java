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
 * 用户药箱条目与关联药档管理服务实现。
 * <p>实现：药箱条目与关联药档的增删改查，删除时级联清理提醒与日志。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class UserMedicineServiceImpl implements UserMedicineService {

    /** 用户药箱条目表数据访问器。 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒计划表数据访问器，删除药箱条目时级联清理。 */
    private final ReminderMapper reminderMapper;
    /** 服药打卡日志表数据访问器，删除提醒前级联清理。 */
    private final ReminderLogMapper reminderLogMapper;
    /** 家庭关系服务，负责归属解析与家人绑定关系校验。 */
    private final FamilyService familyService;
    /** 药品档案服务，维护 medicines 表扫药/手动录入档案。 */
    private final MedicineService medicineService;
    /** 平台药品库数据访问器。 */
    private final MedicineLibraryMapper medicineLibraryMapper;

    /**
     * {@inheritDoc}
     * <p>实现：加载平台药品库记录并映射为 AddMedicineRequest（商品名为空时取通用名，规则摘要回落用量摘要），
     * 再委托 {@link #add(String, AddMedicineRequest)} 执行去重与药箱写入，全程在同一事务内。</p>
     * @throws BizException 药品库记录不存在（{@code LIBRARY_MEDICINE_NOT_FOUND}）或商品名与通用名均为空（{@code MEDICINE_NAME_EMPTY}）时抛出
     */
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

    /**
     * {@inheritDoc}
     * <p>实现：先通过家庭服务解析归属用户 ownerUserId（targetUserId 非本人时校验已绑定家人）；按 owner+medicineId 或 owner+name 去重，
     * 命中去重直接返回已有条目；未传 medicineId 时先创建 medicines 药档再写入药箱条目（记录 owner 与实际操作人 actor），
     * 规则文本为空时依次回落用量摘要和默认提示文案。</p>
     * @throws BizException 目标用户无家庭代管权限时由家庭服务抛出
     */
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
     *
     * @param request 添加药品请求
     * @return 待插入的药品档案实体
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

    /**
     * 字符串去空白并将空白串归一化为 null。
     *
     * @param value 原始字符串，可为 null
     * @return 去首尾空白后的非空字符串，空白时返回 null
     */
    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 字符串去空白并将 null/空白串归一化为空串。
     *
     * @param value 原始字符串，可为 null
     * @return 去首尾空白后的字符串，空白时返回 {@code ""}
     */
    private static String blankToEmpty(String value) {
        return StringUtils.hasText(value) ? value.trim() : "";
    }

    /**
     * {@inheritDoc}
     * <p>实现：解析归属用户后按创建时间倒序返回其药箱列表。</p>
     * @throws BizException 代查目标用户非本人且未绑定家人时由家庭服务抛出
     */
    @Override
    public List<UserMedicine> list(String userId, String targetUserId) {
        String ownerUserId = familyService.resolveOwnerUserId(userId, targetUserId);
        return userMedicineMapper.selectList(
                new LambdaQueryWrapper<UserMedicine>()
                        .eq(UserMedicine::getOwnerUserId, ownerUserId)
                        .orderByDesc(UserMedicine::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：纯主键查询，不做归属校验。</p>
     * @throws BizException 药箱条目不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    @Override
    public UserMedicine getById(Long id) {
        UserMedicine medicine = userMedicineMapper.selectById(id);
        if (medicine == null) {
            throw new BizException(MEDICINE_NOT_FOUND);
        }
        return medicine;
    }

    /**
     * {@inheritDoc}
     * <p>实现：非本人且 owner 非空时校验是否为已绑定家人（只读场景家人可查看）。</p>
     * @throws BizException 药箱条目不存在或无家庭查看权限时抛出
     */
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

    /**
     * {@inheritDoc}
     * <p>实现：复用带归属校验的查询；关联 medicines 药档若已被删除（抛 BizException）则忽略并仅返回药箱基础信息。</p>
     * @throws BizException 药箱条目不存在或无查看权限时抛出
     */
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

    /**
     * {@inheritDoc}
     * <p>实现：仅允许 owner 本人修改（家人不可代改）；不可量化时清空余量文本。同步逻辑：无 medicineId 时新建 medicines 药档并回填关联，
     * 有 medicineId 时更新对应药档字段；最后更新药箱条目并返回聚合详情。</p>
     * @throws BizException 药箱条目不存在或无修改权限（{@code PERMISSION_MODIFY_MEDICINE}）时抛出
     */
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

    /**
     * 聚合药箱条目与药档。药档字段优先，空则回落药箱字段。
     *
     * @param um      药箱条目实体
     * @param archive 关联药品档案实体，可为 null
     * @return 药箱详情出参
     */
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

    /**
     * 优先返回第一个非空白字符串（去首尾空白），均为空白时返回 null。
     *
     * @param primary  优先取值
     * @param fallback 兜底取值
     * @return 首个非空白字符串或 null
     */
    private static String firstNonBlank(String primary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary.trim();
        }
        if (StringUtils.hasText(fallback)) {
            return fallback.trim();
        }
        return null;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅允许 owner 本人删除；事务内将关联提醒全部软停用（enabled=false），最后删除药箱条目本身；
     * <b>不删除任何服药打卡日志</b>，也不删除共享的 medicines 药档记录。</p>
     * @throws BizException 药箱条目不存在或无删除权限（{@code PERMISSION_DELETE_MEDICINE}）时抛出
     */
    @Override
    @Transactional
    public void delete(String userId, Long id) {
        UserMedicine medicine = getById(id);
        if (!medicine.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_DELETE_MEDICINE);
        }

        // 药箱条目删除：关联提醒统一软停用并保留打卡日志（日志自带药名/时刻快照），历史服药档案完整保留
        List<Reminder> reminders = reminderMapper.selectList(
                new LambdaQueryWrapper<Reminder>()
                        .eq(Reminder::getUserMedicineId, id));
        LocalDateTime now = LocalDateTime.now();
        for (Reminder reminder : reminders) {
            if (reminder != null && !Boolean.FALSE.equals(reminder.getEnabled())) {
                reminder.setEnabled(false);
                reminder.setUpdatedAt(now);
                reminderMapper.updateById(reminder);
            }
        }
        userMedicineMapper.deleteById(id);
    }
}
