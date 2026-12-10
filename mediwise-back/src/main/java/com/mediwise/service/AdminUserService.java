package com.mediwise.service;

import com.mediwise.dto.response.AdminUserResponse;

import java.util.List;
import java.util.Map;

/**
 * 管理端 App 用户管理服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminUserService {

    /**
     * 查询全部 App 用户。
     *
     * @return 用户列表
     */
    List<AdminUserResponse> list();

    /**
     * 修改用户账号状态。
     *
     * @param id   用户主键
     * @param body 含 status：active / disabled
     * @throws com.mediwise.common.exception.BizException 用户不存在或状态非法时抛出
     */
    void updateStatus(String id, Map<String, String> body);

    /**
     * 按主键删除用户。
     *
     * @param id 用户主键
     */
    void delete(String id);
}