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
 * {@inheritDoc}
 * <p>实现：绑定关系与待激活药品在事务内落库，并校验双方权限与状态。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class FamilyServiceImpl implements FamilyService {

    private final FamilyRelationMapper familyRelationMapper;
    private final FamilyPendingMedicineMapper pendingMedicineMapper;
    private final UserMapper userMapper;
    private final UserMedicineMapper userMedicineMapper;
    private final ReminderMapper reminderMapper;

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

    @Override
    @Transactional
    public void unbind(String userId, Long relationId) {
        FamilyRelation relation = familyRelationMapper.selectById(relationId);
        if (relation == null) {
            throw new BizException(RELATION_NOT_FOUND);
        }
        if (!relation.getOwnerUserId().equals(userId)) {
            throw new BizException(PERMISSION_UNBIND);
        }
        familyRelationMapper.deleteById(relationId);
    }

    @Override
    @Transactional
    public void createPending(String userId, CreatePendingRequest request) {
        ensureAccepted(userId, request.getOwnerUserId());

        FamilyPendingMedicine pending = new FamilyPendingMedicine();
        pending.setOwnerUserId(request.getOwnerUserId());
        pending.setActorUserId(userId);
        pending.setName(request.getName());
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

    @Override
    public List<FamilyPendingMedicine> getInbox(String userId) {
        return pendingMedicineMapper.selectList(
                new LambdaQueryWrapper<FamilyPendingMedicine>()
                        .eq(FamilyPendingMedicine::getOwnerUserId, userId)
                        .orderByDesc(FamilyPendingMedicine::getCreatedAt));
    }

    @Override
    public List<FamilyPendingMedicine> getSent(String userId) {
        return pendingMedicineMapper.selectList(
                new LambdaQueryWrapper<FamilyPendingMedicine>()
                        .eq(FamilyPendingMedicine::getActorUserId, userId)
                        .orderByDesc(FamilyPendingMedicine::getCreatedAt));
    }

    @Override
    @Transactional
    public void activatePending(String userId, Long id) {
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

        if (pending.getDraftPlan() != null) {
            CreatePendingRequest.DraftPlan plan = JSON.parseObject(pending.getDraftPlan(), CreatePendingRequest.DraftPlan.class);
            if (plan.getTimes() != null) {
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
                    reminder.setDailyFrequency(plan.getFrequency() != null ? plan.getFrequency() : 1);
                    reminder.setMealTiming(plan.getMealTiming() != null ? plan.getMealTiming() : MEAL_NONE);
                    reminder.setPlanId(planId);
                    reminder.setCreatedAt(LocalDateTime.now());
                    reminderMapper.insert(reminder);
                }
            }
        }

        pending.setStatus(ACTIVATED_STATUS);
        pending.setActivatedAt(LocalDateTime.now());
        pending.setActivatedBy(userId);
        pending.setUserMedicineId(userMedicine.getId());
        pending.setUpdatedAt(LocalDateTime.now());
        pendingMedicineMapper.updateById(pending);
    }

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

    @Override
    public void ensureAccepted(String actorUserId, String ownerUserId) {
        if (actorUserId.equals(ownerUserId)) {
            return;
        }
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
