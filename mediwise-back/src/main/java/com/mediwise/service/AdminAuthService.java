package com.mediwise.service;

import com.mediwise.dto.request.AdminLoginRequest;
import com.mediwise.entity.AdminAccount;

import java.util.List;
import java.util.Map;

/**
 * 管理端认证与管理员账号维护服务。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminAuthService {

    /**
     * 管理员登录，校验账号密码并签发会话 token。
     *
     * @param request 登录请求（用户名、密码）
     * @return 含 token、role、username 的键值对
     * @throws com.mediwise.common.exception.BizException 凭据错误或账号禁用时抛出
     */
    Map<String, Object> login(AdminLoginRequest request);

    /**
     * 校验 Authorization 中的 token 是否仍有效。
     *
     * @param authorization 请求头 Authorization 原串（可带 Bearer 前缀）
     * @return 含 username、role 的键值对
     * @throws com.mediwise.common.exception.BizException token 无效或已过期时抛出
     */
    Map<String, Object> verify(String authorization);

    /**
     * 首次部署引导：库中无管理员时创建默认超级管理员。
     *
     * @throws com.mediwise.common.exception.BizException 已存在管理员时抛出
     */
    void bootstrap();

    /**
     * 超级管理员创建新管理员账号。
     *
     * @param authorization 操作者 Authorization 头
     * @param body          username、password、role（可选，默认 operator）
     * @throws com.mediwise.common.exception.BizException 未登录、无权或参数不合法时抛出
     */
    void create(String authorization, Map<String, String> body);

    /**
     * 列出全部管理员账号。
     *
     * @return 管理员列表
     */
    List<AdminAccount> list();

    /**
     * 超级管理员修改目标管理员启用/禁用状态。
     *
     * @param authorization 操作者 Authorization 头
     * @param username      目标管理员登录名
     * @param body          含 status：enabled / disabled
     * @throws com.mediwise.common.exception.BizException 未登录、无权、目标不存在或状态非法时抛出
     */
    void updateStatus(String authorization, String username, Map<String, String> body);

    /**
     * 超级管理员删除指定管理员账号。
     *
     * @param authorization 操作者 Authorization 头
     * @param username      目标管理员登录名
     * @throws com.mediwise.common.exception.BizException 未登录或无权时抛出
     */
    void delete(String authorization, String username);
}