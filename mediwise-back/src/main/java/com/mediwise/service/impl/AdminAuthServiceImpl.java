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

    private final AdminAccountMapper accountMapper;
    private final AdminSessionMapper sessionMapper;
    private final RedisUtil redisUtil;

    /**
     * {@inheritDoc}
     * <p>实现：密码 SHA-256 与库中 password_hash 比对；会话 TTL 8 小时。</p>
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
     * <p>仅超级管理员可创建；角色白名单不含 super_admin，避免越权提权。</p>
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

    /** 可分配给新建账号的角色（不含超级管理员）。 */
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
     */
    @Override
    public void delete(String authorization, String username) {
        requireSuperAdmin(authorization, ADMIN_DELETE_DENIED);
        accountMapper.delete(
                new LambdaQueryWrapper<AdminAccount>()
                        .eq(AdminAccount::getUsername, username));
    }

    private static String extractToken(String authorization) {
        return authorization.startsWith("Bearer ") ? authorization.substring(7) : authorization;
    }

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