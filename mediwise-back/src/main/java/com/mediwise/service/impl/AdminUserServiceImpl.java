package com.mediwise.service.impl;

import com.mediwise.common.converter.UserConverter;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.response.AdminUserResponse;
import com.mediwise.entity.User;
import com.mediwise.mapper.UserMapper;
import com.mediwise.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端 App 用户管理服务实现。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AdminUserServiceImpl implements AdminUserService {

    /** App 用户 Mapper。 */
    private final UserMapper userMapper;

    /**
     * {@inheritDoc}
     * <p>实现：全表查询用户并通过 UserConverter 转换为管理端返回结构。</p>
     */
    @Override
    public List<AdminUserResponse> list() {
        return UserConverter.toAdminUsers(userMapper.selectList(null));
    }

    /**
     * {@inheritDoc}
     * <p>实现：仅允许 active / disabled 两种状态值，更新 status 与 updatedAt。</p>
     */
    @Override
    public void updateStatus(String id, Map<String, String> body) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(USER_NOT_FOUND);
        }
        // 与 App 一致：active 正常 / disabled 禁用（禁止登录）
        String newStatus = body.get("status");
        if (!"active".equals(newStatus) && !"disabled".equals(newStatus)) {
            throw new BizException(STATUS_VALUE_ACTIVE_DISABLED);
        }
        user.setStatus(newStatus);
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
    }

    /**
     * {@inheritDoc}
     * <p>实现：按主键删除用户记录，id 不存在时静默忽略。</p>
     */
    @Override
    public void delete(String id) {
        userMapper.deleteById(id);
    }
}