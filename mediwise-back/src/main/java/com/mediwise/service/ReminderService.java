package com.mediwise.service;

import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.dto.response.ReminderResponse;

import java.util.List;
import java.util.Map;

/**
 * 用药提醒计划与打卡服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface ReminderService {

    /**
     * 为药箱条目创建 / 覆盖提醒计划。
     *
     * @param userId  当前用户
     * @param request 计划参数
     * @return 生成的提醒列表
     */
    List<ReminderResponse> createPlan(String userId, CreateReminderPlanRequest request);

    /**
     * 查询提醒列表（本人或已绑定家人）。
     *
     * @param userId       当前用户
     * @param targetUserId 可选，查看家人时使用
     * @return 提醒列表
     */
    List<ReminderResponse> list(String userId, String targetUserId);

    /**
     * 带归属校验的提醒详情。
     *
     * @param userId 当前用户
     * @param id     提醒主键
     * @return 提醒出参
     */
    ReminderResponse getById(String userId, Long id);

    /**
     * 删除提醒及其打卡日志。
     *
     * @param userId 当前用户
     * @param id     提醒主键
     */
    void delete(String userId, Long id);

    /**
     * 服药打卡。
     *
     * @param userId  当前用户
     * @param request 打卡参数
     * @return 积分等结果
     */
    Map<String, Object> takeMedicine(String userId, TakeMedicineRequest request);

    /**
     * 按药箱条目查询提醒（带归属校验）。
     *
     * @param userId          当前用户
     * @param userMedicineId  药箱条目 id
     * @return 提醒列表
     */
    List<ReminderResponse> getByUserMedicineId(String userId, Long userMedicineId);
}