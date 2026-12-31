package com.mediwise.service.impl;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.CreatePendingRequest;
import com.mediwise.entity.*;
import com.mediwise.mapper.*;
import com.mediwise.service.FamilyService;
import com.mediwise.dto.response.FamilyRelationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.mediwise.common.constant.AppConstants.*;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 家人绑定与代管药箱待激活流程实现。
 * <p>实现：绑定关系与待激活药品在事务内落库，并校验双方权限与状态。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class FamilyServiceImpl implements FamilyService {

    /** 家庭绑定关系 Mapper */
    private final FamilyRelationMapper familyRelationMapper;
    /** 家人代管待激活药品 Mapper */
    private final FamilyPendingMedicineMapper pendingMedicineMapper;
    /** 用户 Mapper，查询绑定对象资料及昵称头像 */
    private final UserMapper userMapper;
    /** 用户药箱 Mapper，待激活草稿激活后写入正式药品 */
    private final UserMedicineMapper userMedicineMapper;
    /** 提醒计划 Mapper，激活草稿时按计划批量生成提醒 */
    private final ReminderMapper reminderMapper;

    /**
     * {@inheritDoc}
     * <p>实现：校验不能绑定本人、目标用户存在且未重复绑定后，直接写入状态为 {@code accepted} 的单向关系（owner 为当前用户，member 为目标用户），无需对方确认；事务内落库。</p>
     *
     * @param userId       当前用户
     * @param targetUserId 对方用户 id
     * @throws BizException 绑定本人、目标用户不存在或已绑定该成员时抛出
     */
    @Override
    @Transactional
    public void bind(String userId, String targetUserId) {
        if (userId.equals(targetUserId)) {
            throw new BizException(CANNOT_BIND_SELF);
        }

        User target = userMapper.selectById(targetUserId);
        if (target == null) {
            throw new BizException(TARGET_USER_NOT_FOUND);
        }

        // 检查当前用户作为归属方是否已绑定过该成员
        FamilyRelation existing = familyRelationMapper.selectOne(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getOwnerUserId, userId)
                        .eq(FamilyRelation::getMemberUserId, targetUserId));
        if (existing != null) {
            throw new BizException(ALREADY_BOUND_MEMBER);
        }

        FamilyRelation relation = new FamilyRelation();
        relation.setOwnerUserId(userId);
        relation.setMemberUserId(targetUserId);
        relation.setStatus(FAMILY_ACCEPTED);
        relation.setCreatedAt(LocalDateTime.now());
        relation.setUpdatedAt(LocalDateTime.now());
        familyRelationMapper.insert(relation);
    }

    /**
     * {@inheritDoc}
     * <p>实现：同时查询当前用户作为归属方（owner）与成员方（member）的已接受（accepted）关系并按关系 id 去重；VO 中的昵称与头像取自对方用户资料，对方用户不存在时回退为空串。</p>
     *
     * @param userId 当前用户
     * @return 已绑定家人关系 VO 列表
     */
    @Override
    public List<FamilyRelationVO> getRelations(String userId) {
        List<FamilyRelation> asOwner = familyRelationMapper.selectList(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getOwnerUserId, userId)
                        .eq(FamilyRelation::getStatus, FAMILY_ACCEPTED));

        List<FamilyRelation> asMember = familyRelationMapper.selectList(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getMemberUserId, userId)
                        .eq(FamilyRelation::getStatus, FAMILY_ACCEPTED));

        // 合并双向查询结果并按主键去重
        List<FamilyRelation> all = new ArrayList<>(asOwner);
        for (FamilyRelation r : asMember) {
            boolean dup = false;
            for (FamilyRelation existing : all) {
                if (existing.getId().equals(r.getId())) { dup = true; break; }
            }
            if (!dup) all.add(r);
        }

        List<FamilyRelationVO> result = new ArrayList<>();
        for (FamilyRelation relation : all) {
            // 取绑定关系中“对方”的用户资料填充展示昵称与头像
            User other = relation.getOwnerUserId().equals(userId)
                    ? userMapper.selectById(relation.getMemberUserId())
                    : userMapper.selectById(relation.getOwnerUserId());
            result.add(FamilyRelationVO.builder()
                    .id(relation.getId())
                    .ownerUserId(relation.getOwnerUserId())
                    .memberUserId(relation.getMemberUserId())
                    .status(relation.getStatus())
                    .nickName(other != null ? other.getNickName() : "")
                    .avatarUrl(other != null ? other.getAvatarUrl() : "")
                    .build());
        }
        return result;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅允许关系中的归属方（ownerUserId）解除绑定，成员方无权解绑；事务内按主键物理删除关系记录。</p>
     *
     * @param userId     当前用户
     * @param relationId 关系主键
     * @throws BizException 关系不存在或当前用户非归属方（无权解绑）时抛出
     */
    @Override
    @Transactional
    public void unbind(String userId, Long relationId) {
        FamilyRelation relation = familyRelationMapper.selectById(relationId);
        if (relation == null) {
            throw new BizException(RELATION_NOT_FOUND);
        }
        // 仅归属方（owner）有权删除绑定关系
        if (!relation.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_UNBIND);
        }
        familyRelationMapper.deleteById(relationId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验操作人对目标归属人的家庭代管权限；草稿初始状态为 {@code pending}，是否量化默认 false、剂量文本与规则默认空串，用药计划序列化为 JSON 快照保存；事务内插入。</p>
     *
     * @param userId  操作人
     * @param request 草稿内容
     * @throws BizException 操作人与目标归属人未建立已接受的家庭关系时抛出
     */
    @Override
    @Transactional
    public void createPending(String userId, CreatePendingRequest request) {
        // 校验代管权限：本人或已建立 accepted 关系的家人
        ensureAccepted(userId, request.getOwnerUserId());

        FamilyPendingMedicine pending = new FamilyPendingMedicine();
        pending.setOwnerUserId(request.getOwnerUserId());
        pending.setActorUserId(userId);
        pending.setName(request.getName());
        // 可空字段按默认值兜底，统一落库语义
        pending.setIsQuantifiable(request.getIsQuantifiable() != null ? request.getIsQuantifiable() : false);
        pending.setDoseText(request.getDoseText() != null ? request.getDoseText() : "");
        pending.setTotalAmountText(request.getTotalAmountText());
        pending.setRule(request.getRule() != null ? request.getRule() : "");
        if (request.getDraftPlan() != null) {
            pending.setDraftPlan(JSON.toJSONString(request.getDraftPlan()));
        }
        pending.setStatus(PENDING_STATUS);
        pending.setCreatedAt(LocalDateTime.now());
        pending.setUpdatedAt(LocalDateTime.now());
        pendingMedicineMapper.insert(pending);
    }

    /**
     * {@inheritDoc}
     * <p>实现：按归属用户（ownerUserId）查询其全部代管药品草稿（含待处理、已激活、已忽略），按创建时间倒序排列。</p>
     *
     * @param userId 当前用户（被代管方）
     * @return 待处理及历史代管药品列表
     */
    @Override
    public List<FamilyPendingMedicine> getInbox(String userId) {
        return pendingMedicineMapper.selectList(
                new LambdaQueryWrapper<FamilyPendingMedicine>()
                        .eq(FamilyPendingMedicine::getOwnerUserId, userId)
                        .orderByDesc(FamilyPendingMedicine::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：按操作人（actorUserId）查询我发出的代管药品草稿，按创建时间倒序排列。</p>
     *
     * @param userId 当前用户
     * @return 我发出的代管药品列表
     */
    @Override
    public List<FamilyPendingMedicine> getSent(String userId) {
        return pendingMedicineMapper.selectList(
                new LambdaQueryWrapper<FamilyPendingMedicine>()
                        .eq(FamilyPendingMedicine::getActorUserId, userId)
                        .orderByDesc(FamilyPendingMedicine::getCreatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅归属人本人可激活 {@code pending} 状态的草稿；在同一事务内创建正式用户药箱记录，并按草稿计划中的每个时间点生成一条提醒
     * （缺省单次剂量 1、单位“次”、每天重复、餐时 {@code none}、开启震动），最后回写草稿状态为 {@code activated}、激活时间与药箱 id；任一步失败整体回滚。</p>
     *
     * @param userId 当前用户
     * @param id     待激活记录 id
     * @throws BizException 待激活记录不存在、非归属人本人操作或记录已被处理时抛出
     */
    @Override
    @Transactional
    public void activatePending(String userId, Long id) {
        FamilyPendingMedicine pending = pendingMedicineMapper.selectById(id);
        if (pending == null) {
            throw new BizException(FAMILY_PENDING_NOT_FOUND);
        }
        // 仅被代管人本人（owner）有权激活，代管发起人无权代为激活
        if (!pending.getOwnerUserId().equals(userId)) {
            throw new BizException(OPERATION_FORBIDDEN);
        }
        // 幂等状态校验：防止重复激活已激活或已忽略的草稿
        if (!PENDING_STATUS.equals(pending.getStatus())) {
            throw new BizException(FAMILY_PENDING_PROCESSED);
        }

        // 将草稿内容转为正式用户药箱记录，保留原代管操作人 actorUserId
        UserMedicine userMedicine = new UserMedicine();
        userMedicine.setOwnerUserId(userId);
        userMedicine.setActorUserId(pending.getActorUserId());
        userMedicine.setName(pending.getName());
        userMedicine.setIsQuantifiable(pending.getIsQuantifiable());
        userMedicine.setDoseText(pending.getDoseText());
        userMedicine.setTotalAmountText(pending.getTotalAmountText());
        userMedicine.setRule(pending.getRule());
        userMedicine.setCreatedAt(LocalDateTime.now());
        userMedicine.setUpdatedAt(LocalDateTime.now());
        userMedicineMapper.insert(userMedicine);

        // 草稿带有用药计划时，按计划中的每个服药时间点批量生成提醒
        if (pending.getDraftPlan() != null) {
            CreatePendingRequest.DraftPlan plan = JSON.parseObject(pending.getDraftPlan(), CreatePendingRequest.DraftPlan.class);
            if (plan.getTimes() != null) {
                // 同一次激活生成的多条提醒共用同一个计划分组 planId
                String planId = "plan_" + userMedicine.getId() + "_" + System.currentTimeMillis();
                String today = com.mediwise.common.util.ChinaTimeUtil.todayString();
                for (String time : plan.getTimes()) {
                    Reminder reminder = new Reminder();
                    reminder.setOwnerUserId(userId);
                    reminder.setActorUserId(pending.getActorUserId());
                    reminder.setUserMedicineId(userMedicine.getId());
                    reminder.setMedicineName(pending.getName());
                    reminder.setTime(time);
                    reminder.setStartDate(today);
                    reminder.setDoseValue(plan.getDoseValue() != null ? plan.getDoseValue() : "1");
                    reminder.setDoseUnit(plan.getDoseUnit() != null ? plan.getDoseUnit() : "次");
                    reminder.setDoseText(plan.getDoseText() != null ? plan.getDoseText() : "");
                    reminder.setRepeatMode(plan.getRepeatMode() != null ? plan.getRepeatMode() : REPEAT_EVERYDAY);
                    if (plan.getCustomWeekdays() != null) {
                        reminder.setCustomWeekdays(JSON.toJSONString(plan.getCustomWeekdays()));
                    }
                    reminder.setNotifyVibrate(true);
                    reminder.setEnabled(true);
                    reminder.setUpdatedAt(LocalDateTime.now());
                    reminder.setDailyFrequency(plan.getFrequency() != null ? plan.getFrequency() : 1);
                    reminder.setMealTiming(plan.getMealTiming() != null ? plan.getMealTiming() : MEAL_NONE);
                    reminder.setPlanId(planId);
                    reminder.setCreatedAt(LocalDateTime.now());
                    reminderMapper.insert(reminder);
                }
            }
        }

        // 回写草稿激活状态与关联药箱 id，标记流程闭环
        pending.setStatus(ACTIVATED_STATUS);
        pending.setActivatedAt(LocalDateTime.now());
        pending.setActivatedBy(userId);
        pending.setUserMedicineId(userMedicine.getId());
        pending.setUpdatedAt(LocalDateTime.now());
        pendingMedicineMapper.updateById(pending);
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅归属人本人可将 {@code pending} 状态的草稿更新为 {@code ignored} 并记录忽略时间；不生成药箱与提醒数据，事务内更新。</p>
     *
     * @param userId 当前用户
     * @param id     待激活记录 id
     * @throws BizException 待激活记录不存在、非归属人本人操作或记录已被处理时抛出
     */
    @Override
    @Transactional
    public void ignorePending(String userId, Long id) {
        FamilyPendingMedicine pending = pendingMedicineMapper.selectById(id);
        if (pending == null) {
            throw new BizException(FAMILY_PENDING_NOT_FOUND);
        }
        if (!pending.getOwnerUserId().equals(userId)) {
            throw new BizException(OPERATION_FORBIDDEN);
        }
        if (!PENDING_STATUS.equals(pending.getStatus())) {
            throw new BizException(FAMILY_PENDING_PROCESSED);
        }

        pending.setStatus(IGNORED_STATUS);
        pending.setIgnoredAt(LocalDateTime.now());
        pending.setUpdatedAt(LocalDateTime.now());
        pendingMedicineMapper.updateById(pending);
    }

    /**
     * {@inheritDoc}
     * <p>实现：查询 owner 与 member 双向任一方向匹配且状态为 {@code accepted} 的关系计数，计数为 0 或 null 时拒绝访问并抛 BizException。</p>
     *
     * @param actorUserId 当前登录用户
     * @param ownerUserId 数据归属用户
     * @throws BizException 双方未建立已接受的家庭绑定关系时抛出
     */
    @Override
    public void ensureAccepted(String actorUserId, String ownerUserId) {
        if (actorUserId.equals(ownerUserId)) {
            return;
        }
        // 双向任一方向存在 accepted 关系即视为已绑定
        Long count = familyRelationMapper.selectCount(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getStatus, FAMILY_ACCEPTED)
                        .and(wrapper -> wrapper
                                .eq(FamilyRelation::getOwnerUserId, ownerUserId)
                                .eq(FamilyRelation::getMemberUserId, actorUserId)
                                .or()
                                .eq(FamilyRelation::getOwnerUserId, actorUserId)
                                .eq(FamilyRelation::getMemberUserId, ownerUserId)));
        if (count == null || count == 0) {
            throw new BizException(PERMISSION_FAMILY_ACCESS);
        }
    }

    /**
     * {@inheritDoc}
     * <p>实现：targetUserId 为 null、空白或等于本人时直接返回本人；否则先调用 {@link #ensureAccepted} 校验家庭代管权限再返回目标用户。</p>
     *
     * @param actorUserId  当前登录用户
     * @param targetUserId 可选，代查的家庭成员用户主键
     * @return 实际读写数据的 ownerUserId
     */
    @Override
    public String resolveOwnerUserId(String actorUserId, String targetUserId) {
        if (targetUserId == null || targetUserId.isBlank() || targetUserId.equals(actorUserId)) {
            return actorUserId;
        }
        ensureAccepted(actorUserId, targetUserId);
        return targetUserId;
    }
}
