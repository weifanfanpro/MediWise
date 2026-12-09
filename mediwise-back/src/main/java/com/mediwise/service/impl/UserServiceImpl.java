package com.mediwise.service.impl;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.entity.User;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.UserService;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

import static com.mediwise.common.constant.AppConstants.REDIS_USER_PROFILE;

/**
 * 用户资料服务实现。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final MinioUtil minioUtil;
    private final RedisUtil redisUtil;

    /**
     * {@inheritDoc}
     * <p>实现：返回的 {@link User} 实体会被序列化成接口响应，这里统一把 {@code passwordHash}
     * 置空，避免密码哈希随 {@code /auth/me} 等接口外泄。</p>
     */
    @Override
    public User getUserById(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException("用户不存在");
        }
        // 实体字段清空（MyBatis-Plus 默认会忽略 null 字段，不会误写库）
        user.setPasswordHash(null);
        return user;
    }

    /**
     * {@inheritDoc}
     * <p>实现：只更新传入的字段，其余保持不变；更新后删除资料缓存。</p>
     */
    @Override
    public void updateProfile(String userId, UpdateProfileRequest request) {
        User user = getUserById(userId);
        if (request.getNickName() != null) {
            user.setNickName(request.getNickName());
        }
        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(request.getAvatarUrl());
        }
        if (request.getGender() != null) {
            user.setGender(request.getGender());
        }
        // 电话 / 邮箱：允许传空串清空；未传则保持原值
        if (request.getPhone() != null) {
            user.setPhone(request.getPhone().trim());
        }
        if (request.getEmail() != null) {
            user.setEmail(request.getEmail().trim());
        }
        user.setUpdatedAt(LocalDateTime.now());
        // 只写回资料字段：getUserById 已把 passwordHash 置空，
        // 若整实体更新会把库中的密码哈希一并覆盖为空，导致该用户再也无法用密码登录
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, userId)
                .set(User::getNickName, user.getNickName())
                .set(User::getAvatarUrl, user.getAvatarUrl())
                .set(User::getGender, user.getGender())
                .set(User::getPhone, user.getPhone())
                .set(User::getEmail, user.getEmail())
                .set(User::getUpdatedAt, user.getUpdatedAt()));
        redisUtil.delete(REDIS_USER_PROFILE + userId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：先上传到 MinIO 拿到可访问 URL，再回写头像字段并清理缓存。</p>
     */
    @Override
    public String uploadAvatar(String userId, MultipartFile file) {
        String url = minioUtil.uploadAvatar(file, userId);
        User user = getUserById(userId);
        LocalDateTime now = LocalDateTime.now();
        // 同样只更新头像字段，避免把已置空的密码哈希写回数据库
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, userId)
                .set(User::getAvatarUrl, url)
                .set(User::getUpdatedAt, now));
        redisUtil.delete(REDIS_USER_PROFILE + userId);
        return url;
    }
}
