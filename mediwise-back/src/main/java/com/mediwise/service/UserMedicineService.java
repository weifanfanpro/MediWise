package com.mediwise.service;

import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.dto.response.UserMedicineDetailVO;
import com.mediwise.entity.UserMedicine;

import java.util.List;

/**
 * 用户药箱增删改查及与 medicines 档案同步。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface UserMedicineService {

    /**
     * 向药箱添加药品；request.targetUserId 非空且已绑定家人时加入对方药箱。
     *
     * @param userId  当前操作人
     * @param request 添加参数
     * @return 药箱条目
     */
    UserMedicine add(String userId, AddMedicineRequest request);

    /**
     * 从平台药品库加入药箱；若同药已存在则直接返回已有条目。
     *
     * @param userId    当前用户
     * @param libraryId 药品库主键
     * @return 药箱条目
     */
    UserMedicine addFromLibrary(String userId, Long libraryId);

    /**
     * 药箱列表（本人或家人）。
     *
     * @param userId       当前用户
     * @param targetUserId 可选家人 id
     * @return 条目列表
     */
    List<UserMedicine> list(String userId, String targetUserId);

    /**
     * 按主键查询（无归属校验）。
     *
     * @param id 条目 id
     * @return 药箱条目
     */
    UserMedicine getById(Long id);

    /**
     * 带归属校验的查询。
     *
     * @param userId 当前用户
     * @param id     条目 id
     * @return 药箱条目
     */
    UserMedicine getById(String userId, Long id);

    /**
     * 药箱详情（含 medicines 药档字段）。
     *
     * @param userId 当前用户
     * @param id     条目 id
     * @return 详情 VO
     */
    UserMedicineDetailVO getDetail(String userId, Long id);

    /**
     * 更新药箱条目并同步药档。
     *
     * @param userId  当前用户
     * @param id      条目 id
     * @param request 更新参数
     * @return 更新后详情
     */
    UserMedicineDetailVO update(String userId, Long id, UpdateUserMedicineRequest request);

    /**
     * 从药箱删除药品。
     *
     * @param userId 当前用户
     * @param id     条目 id
     */
    void delete(String userId, Long id);
}