package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.JwtUtil;
import com.mediwise.common.util.PasswordUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.dto.request.AppPasswordLoginRequest;
import com.mediwise.dto.request.AppRegisterRequest;
import com.mediwise.dto.response.LoginResponse;
import com.mediwise.entity.User;
import com.mediwise.entity.UserPointsWallet;
import com.mediwise.mapper.UserMapper;
import com.mediwise.mapper.UserPointsWalletMapper;
import com.mediwise.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static com.mediwise.common.constant.AppConstants.NEW_USER_POINTS;
import static com.mediwise.common.constant.AppConstants.REDIS_TOKEN_PREFIX;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 认证服务实现：App 账号密码登录。
 * <p>用户主键规则为 {@code app_<账号>}，由 users.account 唯一索引保证登录名唯一。</p>
 * <p>会话落地：JWT 只负责签名与过期，真正的「当前有效 token」存在 Redis
 * {@code auth:token:<用户主键>}，由 {@link com.mediwise.interceptor.JwtInterceptor} 比对，
 * 所以重新登录会让旧设备上的 token 立即失效。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    /** App 账号主键前缀；登录名唯一 */
    private static final String APP_PRIMARY_KEY_PREFIX = "app_";

    /** 账号状态：正常 */
    private static final String STATUS_ACTIVE = "active";

    /** 账号状态：禁用，禁止登录但保留数据 */
    private static final String STATUS_DISABLED = "disabled";

    /** 用户表 Mapper：按 account 查询/插入用户并更新登录时间 */
    private final UserMapper userMapper;
    /** 积分钱包 Mapper：注册建号时同步写入初始积分钱包 */
    private final UserPointsWalletMapper pointsWalletMapper;
    /** JWT 工具：负责 token 的签名生成与有效期声明 */
    private final JwtUtil jwtUtil;
    /** Redis 工具：写入当前唯一有效的登录 token，支撑单点登录互踢 */
    private final RedisUtil redisUtil;

    /** token 有效期，单位秒；同时用于 JWT 过期声明、Redis TTL 与响应 expiresIn */
    @Value("${mediwise.jwt.expiration}")
    private long expiration;

    // ==================== App：账号密码 ====================

    /**
     * {@inheritDoc}
     * <p>实现：账号先 trim + 转小写，保证「Zhang」与「zhang」是同一个账号；
     * 先查重，再依赖库上的唯一索引兜底并发注册；建号与积分钱包在同一事务内。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse appRegister(AppRegisterRequest request) {
        String account = normalizeAccount(request.getAccount());

        // 友好提示：绝大多数重复注册能在这里被拦住
        if (existsAppAccount(account)) {
            throw new BizException(ACCOUNT_ALREADY_REGISTERED);
        }

        String primaryKey = APP_PRIMARY_KEY_PREFIX + account;
        User user;
        try {
            user = createUser(
                    primaryKey,
                    account,
                    PasswordUtil.hash(request.getPassword()),
                    request.getNickName(),
                    null,
                    account
            );
        } catch (DuplicateKeyException e) {
            // 并发注册同一账号：查重与插入之间的竞态由数据库唯一索引兜底
            log.warn("并发注册命中唯一索引: account={}", account);
            throw new BizException(ACCOUNT_ALREADY_REGISTERED);
        }
        log.info("App 注册成功: account={}", account);
        return issueToken(user);
    }

    /**
     * {@inheritDoc}
     * <p>实现：按账号精确定位用户；账号不存在与密码错误返回同一句提示；
     * 禁用账号在密码正确后才提示，避免泄露账号状态。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse appLogin(AppPasswordLoginRequest request) {
        String account = normalizeAccount(request.getAccount());
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>()
                        .eq(User::getAccount, account));

        // 统一提示，避免暴露账号是否存在；密码为空时 verify 直接返回 false
        if (user == null || !PasswordUtil.verify(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ACCOUNT_PASSWORD_ERROR);
        }
        if (STATUS_DISABLED.equals(user.getStatus())) {
            throw new BizException(ACCOUNT_BANNED);
        }

        touchLogin(user);
        return issueToken(user);
    }

    // ==================== 公共 ====================

    /**
     * {@inheritDoc}
     * <p>实现：签发新 token 并覆盖 Redis 中的会话，有效期重置为完整周期。</p>
     */
    @Override
    public String refreshToken(String accountId) {
        String token = jwtUtil.generateToken(accountId);
        // 覆盖 Redis 单会话记录并续满有效期，旧 token 即使 JWT 签名未过期也无法再通过拦截器比对
        redisUtil.set(REDIS_TOKEN_PREFIX + accountId, token, expiration, TimeUnit.SECONDS);
        return token;
    }

    /**
     * 账号归一化：去首尾空白并转小写。
     *
     * @param rawAccount 原始账号，已在 DTO 层保证非空
     * @return 用于查询与存储的规范化账号
     */
    private String normalizeAccount(String rawAccount) {
        return rawAccount.trim().toLowerCase();
    }

    /**
     * 判断 App 账号是否已存在。
     *
     * @param account 已归一化的账号
     * @return 已存在返回 true
     */
    private boolean existsAppAccount(String account) {
        Long count = userMapper.selectCount(
                new LambdaQueryWrapper<User>()
                        .eq(User::getAccount, account));
        return count != null && count > 0;
    }

    /**
     * 创建用户并初始化积分钱包。
     *
     * @param id              用户主键
     * @param account         App 登录账号
     * @param passwordHash    密码哈希
     * @param nickName        昵称为空时用 defaultNickName 兜底
     * @param avatarUrl       头像地址，为空时存空串而非 NULL，方便前端直接渲染
     * @param defaultNickName 默认昵称
     * @return 已落库的用户实体
     */
    private User createUser(String id, String account, String passwordHash,
                            String nickName, String avatarUrl, String defaultNickName) {
        LocalDateTime now = LocalDateTime.now();
        User user = new User();
        user.setId(id);
        user.setAccount(account);
        user.setPasswordHash(passwordHash);
        user.setNickName(nickName != null && !nickName.isBlank() ? nickName : defaultNickName);
        user.setAvatarUrl(avatarUrl != null ? avatarUrl : "");
        // 默认性别 0（未设置），初始状态 active 可直接登录
        user.setGender(0);
        user.setStatus(STATUS_ACTIVE);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        user.setLastLoginAt(now);
        userMapper.insert(user);

        // 新用户赠送积分，钱包主键复用用户主键
        UserPointsWallet wallet = new UserPointsWallet();
        wallet.setUserId(id);
        wallet.setPointsBalance(NEW_USER_POINTS);
        wallet.setCreatedAt(now);
        wallet.setUpdatedAt(now);
        pointsWalletMapper.insert(wallet);

        return user;
    }

    /**
     * 更新最近登录时间。
     *
     * @param user 当前用户
     */
    private void touchLogin(User user) {
        LocalDateTime now = LocalDateTime.now();
        user.setLastLoginAt(now);
        user.setUpdatedAt(now);
        userMapper.updateById(user);
    }

    /**
     * 签发 token、写入 Redis 并组装登录响应。
     * <p>写入 Redis 是单点登录的关键：同一用户重复登录会覆盖，旧 token 随即失效。</p>
     *
     * @param user 已通过校验的用户
     * @return 登录响应
     */
    private LoginResponse issueToken(User user) {
        String token = jwtUtil.generateToken(user.getId());
        redisUtil.set(REDIS_TOKEN_PREFIX + user.getId(), token, expiration, TimeUnit.SECONDS);

        return LoginResponse.builder()
                .token(token)
                .expiresIn(expiration)
                .user(LoginResponse.UserInfo.builder()
                        .id(user.getId())
                        .nickName(user.getNickName())
                        .avatarUrl(user.getAvatarUrl())
                        .gender(user.getGender())
                        .phone(user.getPhone())
                        .email(user.getEmail())
                        .account(user.getAccount())
                        .build())
                .build();
    }
}
