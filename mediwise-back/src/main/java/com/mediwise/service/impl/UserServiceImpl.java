package com.mediwise.service.impl;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.MinioUtil;
import com.mediwise.common.util.RedisUtil;
import com.mediwise.common.converter.UserConverter;
import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.dto.response.UserProfileResponse;
import com.mediwise.entity.User;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.UserService;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

import static com.mediwise.common.constant.AppConstants.REDIS_USER_PROFILE;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 用户资料服务实现。
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    /** 用户表数据访问器。 */
    private final UserMapper userMapper;
    /** MinIO 对象存储工具，用于上传用户头像。 */
    private final MinioUtil minioUtil;
    /** Redis 工具，资料变更后清理用户资料缓存。 */
    private final RedisUtil redisUtil;

    /**
     * {@inheritDoc}
     * <p>实现：通过 {@link UserConverter} 转出参，永不包含密码哈希。</p>
     * @throws BizException 用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    @Override
    public UserProfileResponse getUserById(String userId) {
        return UserConverter.toProfile(requireUser(userId));
    }

    /**
     * 按主键加载用户实体，不存在时抛出业务异常。
     *
     * @param userId 用户主键
     * @return 用户实体
     * @throws BizException 用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    private User requireUser(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(USER_NOT_FOUND);
        }
        return user;
    }

    /**
     * {@inheritDoc}
     * <p>实现：只更新传入的字段，其余保持不变；更新后删除资料缓存。</p>
     * @throws BizException 用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    @Override
    public void updateProfile(String userId, UpdateProfileRequest request) {
        User user = requireUser(userId);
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
        // 只写回资料字段，避免整实体 update 误覆盖 passwordHash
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
     * <p>注意：先上传文件再校验用户存在，用户不存在时 MinIO 中可能遗留已上传对象；上传/数据库失败时抛出异常且不更新资料。</p>
     * @throws BizException 用户不存在（{@code USER_NOT_FOUND}）或头像文件/上传异常时抛出
     */
    @Override
    public String uploadAvatar(String userId, MultipartFile file) {
        String url = minioUtil.uploadAvatar(file, userId);
        requireUser(userId);
        LocalDateTime now = LocalDateTime.now();
        // 只更新头像字段，避免误覆盖 passwordHash
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, userId)
                .set(User::getAvatarUrl, url)
                .set(User::getUpdatedAt, now));
        redisUtil.delete(REDIS_USER_PROFILE + userId);
        return url;
    }
}
