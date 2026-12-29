package com.mediwise.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.dto.request.AdminLoginRequest;
import com.mediwise.entity.AdminAccount;
import com.mediwise.entity.AdminSession;
import com.mediwise.mapper.AdminAccountMapper;
import com.mediwise.mapper.AdminSessionMapper;
import com.mediwise.service.AdminAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.mediwise.common.constant.AppConstants.*;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端认证与管理员账号维护服务实现。
 * <p>会话与 App JWT 分离：token 存 admin_session 表与 Redis {@code admin:session:} 前缀。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AdminAuthServiceImpl implements AdminAuthService {

    /** 管理员账号 Mapper。 */
    private final AdminAccountMapper accountMapper;

    /** 管理员会话 Mapper，用于持久化会话记录。 */
    private final AdminSessionMapper sessionMapper;

    /** Redis 工具类，维护会话 token 到用户名的映射及过期时间。 */
    private final RedisUtil redisUtil;

    /**
     * {@inheritDoc}
     * <p>实现：密码 SHA-256 与库中 password_hash 比对；会话同时写入 admin_session 表与 Redis，TTL 均为 8 小时，并更新最后登录时间。</p>
     */
    @Override
    public Map<String, Object> login(AdminLoginRequest request) {
        AdminAccount account = accountMapper.selectOne(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, request.getUsername()));
        if (account == null) {
            throw new BizException(USERNAME_PASSWORD_ERROR);
        }
        if ("disabled".equals(account.getStatus())) {
            throw new BizException(ACCOUNT_DISABLED);
        }
        String hash = DigestUtil.sha256Hex(request.getPassword());
        if (!hash.equals(account.getPasswordHash())) {
            throw new BizException(USERNAME_PASSWORD_ERROR);
        }

        // 生成无连字符的 UUID 作为会话 token，同时落库并写入 Redis
        String token = UUID.randomUUID().toString().replace("-", "");
        AdminSession session = new AdminSession();
        session.setUsername(account.getUsername());
        session.setToken(token);
        session.setExpiresAt(System.currentTimeMillis() + 8 * 3600 * 1000);
        session.setCreatedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.insert(session);

        redisUtil.set(REDIS_ADMIN_SESSION + token, account.getUsername(), 8, TimeUnit.HOURS);

        account.setLastLoginAt(LocalDateTime.now());
        accountMapper.updateById(account);

        Map<String, Object> data = new HashMap<>();
        data.put("token", token);
        data.put("role", account.getRole());
        data.put("username", account.getUsername());
        return data;
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅依据 Redis 会话键判断 token 有效性；若对应管理员账号已不存在，角色回退为默认运营角色（ROLE_OPERATOR）。</p>
     */
    @Override
    public Map<String, Object> verify(String authorization) {
        String token = extractToken(authorization);
        String username = redisUtil.get(REDIS_ADMIN_SESSION + token);
        if (username == null) {
            throw new BizException(TOKEN_INVALID_OR_EXPIRED);
        }
        AdminAccount account = accountMapper.selectOne(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, username));
        Map<String, Object> data = new HashMap<>();
        data.put("username", username);
        data.put("role", account != null ? account.getRole() : ROLE_OPERATOR);
        return data;
    }

    /**
     * {@inheritDoc}
     * <p>实现：初始账号为 admin / admin123，角色 super_admin，状态 enabled，仅在 admin_account 表为空时允许执行。</p>
     */
    @Override
    public void bootstrap() {
        Long count = accountMapper.selectCount(null);
        if (count > 0) {
            throw new BizException(ADMIN_EXISTS);
        }
        AdminAccount admin = new AdminAccount();
        admin.setUsername("admin");
        admin.setPasswordHash(DigestUtil.sha256Hex("admin123"));
        admin.setRole(ROLE_SUPER_ADMIN);
        admin.setStatus("enabled");
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        accountMapper.insert(admin);
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅超级管理员可创建；角色白名单不含 super_admin 且用户名禁止为 admin（不区分大小写），避免越权提权。</p>
     */
    @Override
    public void create(String authorization, Map<String, String> body) {
        requireSuperAdmin(authorization, ADMIN_CREATE_DENIED);

        String username = body == null ? null : body.get("username");
        String password = body == null ? null : body.get("password");
        if (username == null || username.isBlank()) {
            throw new BizException(USERNAME_REQUIRED);
        }
        username = username.trim();
        if ("admin".equalsIgnoreCase(username)) {
            throw new BizException(USERNAME_RESERVED);
        }
        if (password == null || password.isBlank()) {
            throw new BizException(PASSWORD_REQUIRED);
        }
        if (password.length() < 6) {
            throw new BizException(PASSWORD_MIN_LENGTH);
        }

        Long exists = accountMapper.selectCount(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, username));
        if (exists != null && exists > 0) {
            throw new BizException(USERNAME_EXISTS);
        }

        String role = body.getOrDefault("role", ROLE_OPERATOR);
        if (role == null || role.isBlank()) {
            role = ROLE_OPERATOR;
        }
        if (!isAssignableAdminRole(role)) {
            throw new BizException(ROLE_INVALID);
        }

        AdminAccount admin = new AdminAccount();
        admin.setUsername(username);
        admin.setPasswordHash(DigestUtil.sha256Hex(password));
        admin.setRole(role);
        admin.setStatus("enabled");
        admin.setCreatedBy(resolveOperatorUsername(authorization));
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        accountMapper.insert(admin);
    }

    /**
     * 判断角色是否为可分配给新建账号的角色（不含超级管理员）。
     *
     * @param role 待校验的角色标识
     * @return 属于 operator、cs、tech、finance 之一时返回 true，否则返回 false
     */
    private static boolean isAssignableAdminRole(String role) {
        return ROLE_OPERATOR.equals(role)
                || ROLE_CS.equals(role)
                || ROLE_TECH.equals(role)
                || ROLE_FINANCE.equals(role);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<AdminAccount> list() {
        return accountMapper.selectList(null);
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅超级管理员可操作，状态仅允许 enabled / disabled；禁用后不主动清理该账号已签发的 Redis 会话。</p>
     */
    @Override
    public void updateStatus(String authorization, String username, Map<String, String> body) {
        requireSuperAdmin(authorization, ADMIN_STATUS_DENIED);

        AdminAccount target = accountMapper.selectOne(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, username));
        if (target == null) {
            throw new BizException(ADMIN_NOT_FOUND);
        }
        String newStatus = body.get("status");
        if (!"enabled".equals(newStatus) && !"disabled".equals(newStatus)) {
            throw new BizException(STATUS_VALUE_INVALID);
        }
        target.setStatus(newStatus);
        target.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(target);
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅超级管理员可操作，按用户名删除账号；目标不存在时静默忽略，且不清理其已签发的 Redis 会话。</p>
     */
    @Override
    public void delete(String authorization, String username) {
        requireSuperAdmin(authorization, ADMIN_DELETE_DENIED);
        accountMapper.delete(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, username));
    }

    /**
     * 从 Authorization 头中提取 token，去掉可选的 {@code Bearer } 前缀。
     *
     * @param authorization 请求头 Authorization 原串，不可为 null
     * @return 去除前缀后的 token 字符串
     */
    private static String extractToken(String authorization) {
        return authorization.startsWith("Bearer ") ? authorization.substring(7) : authorization;
    }

    /**
     * 根据 Authorization 头解析当前登录操作者的用户名。
     *
     * @param authorization 请求头 Authorization 原串（可带 Bearer 前缀）
     * @return 当前登录的管理员用户名
     * @throws BizException Redis 中无对应会话（未登录或会话已过期）时抛出
     */
    private String resolveOperatorUsername(String authorization) {
        String token = extractToken(authorization);
        String operator = redisUtil.get(REDIS_ADMIN_SESSION + token);
        if (operator == null) {
            throw new BizException(NOT_LOGGED_IN);
        }
        return operator;
    }

    /**
     * 校验当前操作者为已登录的超级管理员。
     *
     * @param authorization 请求头中的鉴权信息
     * @param deniedMessage 权限不足时的异常提示常量（取自 ExceptionMessageConstants）
     * @throws BizException 未登录、会话过期或操作者角色不是 super_admin 时抛出
     */
    private void requireSuperAdmin(String authorization, String deniedMessage) {
        String operator = resolveOperatorUsername(authorization);
        AdminAccount operatorAccount = accountMapper.selectOne(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, operator));
        if (operatorAccount == null || !ROLE_SUPER_ADMIN.equals(operatorAccount.getRole())) {
            throw new BizException(deniedMessage);
        }
    }
}