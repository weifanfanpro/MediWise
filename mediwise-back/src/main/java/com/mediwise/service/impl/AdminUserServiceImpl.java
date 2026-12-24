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

    private final UserMapper userMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<AdminUserResponse> list() {
        return UserConverter.toAdminUsers(userMapper.selectList(null));
    }

    /**
     * {@inheritDoc}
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
     */
    @Override
    public void delete(String id) {
        userMapper.deleteById(id);
    }
}