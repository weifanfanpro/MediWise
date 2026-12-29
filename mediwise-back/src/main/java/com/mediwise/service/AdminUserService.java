package com.mediwise.service;

import com.mediwise.dto.response.AdminUserResponse;

import java.util.List;
import java.util.Map;

/**
 * 管理端 App 用户管理服务。
 * <p>提供 App 用户查询、账号启停与删除；接口本身不做管理员角色鉴权，权限边界由上层管理端拦截器控制。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminUserService {

    /**
     * 查询全部 App 用户（含正常与禁用状态），不做分页与显式排序。
     *
     * @return 管理端用户出参列表（经 UserConverter 转换），无用户时返回空列表
     */
    List<AdminUserResponse> list();

    /**
     * 修改指定 App 用户的账号状态（仅更新 {@code status} 与 {@code updatedAt}）。
     * <p>状态取值与 App 端一致：{@code active} 正常、{@code disabled} 禁用（禁止密码登录，保留历史数据）。</p>
     *
     * @param id   用户主键（格式为 {@code app_<账号>}）
     * @param body 含 {@code status} 键，仅允许 {@code active} / {@code disabled}
     * @throws com.mediwise.common.exception.BizException 用户不存在（{@code USER_NOT_FOUND}）或状态值非法时抛出
     */
    void updateStatus(String id, Map<String, String> body);

    /**
     * 按主键物理删除 App 用户记录；不级联清理其药箱、提醒、订单或积分钱包等关联数据，也不主动清除 Redis 登录 token。
     *
     * @param id 用户主键（{@code app_<账号>}）；主键不存在时静默忽略，不抛异常
     */
    void delete(String id);
}
