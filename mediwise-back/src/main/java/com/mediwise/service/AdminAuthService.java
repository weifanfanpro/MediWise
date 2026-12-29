package com.mediwise.service;

import com.mediwise.dto.request.AdminLoginRequest;
import com.mediwise.entity.AdminAccount;

import java.util.List;
import java.util.Map;

/**
 * 管理端认证与管理员账号维护服务。
 * <p>管理端会话独立于 App JWT：登录签发 UUID token，同时落库 {@code admin_sessions} 表与 Redis
 * （键前缀 {@code admin:session:}，TTL 均为 8 小时），鉴权仅依据 Redis 会话是否存在。
 * 涉及账号管理的方法仅限超级管理员（{@code super_admin}）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AdminAuthService {

    /**
     * 管理员登录：校验账号存在、状态非禁用及 SHA-256 密码哈希，通过后签发会话 token 并更新最后登录时间。
     * <p>副作用：写入 {@code admin_sessions} 表与 Redis 会话键（8 小时），同一账号重复登录会生成多个并存会话，互不顶号。</p>
     *
     * @param request 登录请求（用户名 {@code username}、明文密码 {@code password}）
     * @return 含 {@code token}（无连字符 UUID）、{@code role}、{@code username} 的键值对
     * @throws com.mediwise.common.exception.BizException 账号不存在或密码错误（{@code USERNAME_PASSWORD_ERROR}）、账号状态为 disabled（{@code ACCOUNT_DISABLED}）时抛出
     */
    Map<String, Object> login(AdminLoginRequest request);

    /**
     * 校验 Authorization 头中的管理端会话 token 是否仍在 Redis 有效期内。
     *
     * @param authorization 请求头 Authorization 原串（可带 {@code Bearer } 前缀，不可为 null）
     * @return 含 {@code username}、{@code role} 的键值对；若对应账号已被删除，角色回退为默认 {@code operator}
     * @throws com.mediwise.common.exception.BizException Redis 中无该会话（未登录、已过期或 token 无效）时抛出
     */
    Map<String, Object> verify(String authorization);

    /**
     * 首次部署引导：仅在 {@code admin_accounts} 表为空时创建默认超级管理员。
     * <p>固定初始账号为 {@code admin}、初始密码为 {@code admin123}（SHA-256 存储），角色 {@code super_admin}，状态 {@code enabled}；部署后应立即修改默认密码。</p>
     *
     * @throws com.mediwise.common.exception.BizException 库中已存在任意管理员账号（{@code ADMIN_EXISTS}）时抛出
     */
    void bootstrap();

    /**
     * 超级管理员创建新管理员账号，初始状态为 {@code enabled}，并记录创建人 {@code createdBy}。
     * <p>为防止越权提权，角色仅允许 {@code operator}（缺省默认）、{@code cs}、{@code tech}、{@code finance}，不允许创建 {@code super_admin}；用户名忽略大小写禁止为 {@code admin}。</p>
     *
     * @param authorization 操作者 Authorization 头（可带 {@code Bearer } 前缀）
     * @param body          参数键值对：{@code username}（必填，去首尾空白）、{@code password}（必填，至少 6 位）、{@code role}（可选，默认 operator）
     * @throws com.mediwise.common.exception.BizException 未登录/会话过期（{@code NOT_LOGGED_IN}）、非超级管理员、用户名为空或保留名 admin、重名、密码过短或角色非法时抛出
     */
    void create(String authorization, Map<String, String> body);

    /**
     * 查询全部管理员账号列表（不做分页与显式排序，不过滤禁用账号）。
     *
     * @return 全部管理员实体列表；空表时返回空列表
     */
    List<AdminAccount> list();

    /**
     * 超级管理员修改目标管理员启用/禁用状态。
     * <p>注意：禁用后仅更新数据库状态，不主动清理该账号已在 Redis 中生效的会话，其已签发 token 在过期前仍可通过会话校验。</p>
     *
     * @param authorization 操作者 Authorization 头
     * @param username      目标管理员登录名
     * @param body          含 {@code status} 键，仅允许 {@code enabled} / {@code disabled}
     * @throws com.mediwise.common.exception.BizException 未登录、非超级管理员、目标账号不存在或状态值非法时抛出
     */
    void updateStatus(String authorization, String username, Map<String, String> body);

    /**
     * 超级管理员按用户名物理删除指定管理员账号。
     * <p>目标不存在时静默忽略；不主动清理目标账号在 Redis 中的残留会话（后续调用 {@link #verify} 时角色回退为 operator）。</p>
     *
     * @param authorization 操作者 Authorization 头
     * @param username      目标管理员登录名
     * @throws com.mediwise.common.exception.BizException 未登录、会话过期或操作者非超级管理员时抛出
     */
    void delete(String authorization, String username);
}
