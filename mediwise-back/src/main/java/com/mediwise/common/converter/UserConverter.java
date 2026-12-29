package com.mediwise.common.converter;

import com.mediwise.dto.response.AdminUserResponse;
import com.mediwise.dto.response.UserProfileResponse;
import com.mediwise.entity.User;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@link User} 与 API DTO 转换；永不拷贝 {@code passwordHash}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public final class UserConverter {

    /** 工具类禁止实例化。 */
    private UserConverter() {
    }

    /**
     * App 用户资料出参。
     *
     * @param user 用户实体
     * @return 出参，不含密码哈希
     */
    public static UserProfileResponse toProfile(User user) {
        if (user == null) {
            return null;
        }
        UserProfileResponse dto = new UserProfileResponse();
        dto.setId(user.getId());
        dto.setNickName(user.getNickName());
        dto.setAvatarUrl(user.getAvatarUrl());
        dto.setAccount(user.getAccount());
        dto.setPhone(user.getPhone());
        dto.setEmail(user.getEmail());
        dto.setGender(user.getGender());
        dto.setStatus(user.getStatus());
        dto.setMemberLevel(user.getMemberLevel());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setUpdatedAt(user.getUpdatedAt());
        dto.setLastLoginAt(user.getLastLoginAt());
        return dto;
    }

    /**
     * 管理端用户列表出参。
     *
     * @param user 用户实体
     * @return 出参，不含密码哈希
     */
    public static AdminUserResponse toAdminUser(User user) {
        if (user == null) {
            return null;
        }
        AdminUserResponse dto = new AdminUserResponse();
        dto.setId(user.getId());
        dto.setNickName(user.getNickName());
        dto.setAvatarUrl(user.getAvatarUrl());
        dto.setAccount(user.getAccount());
        dto.setPhone(user.getPhone());
        dto.setEmail(user.getEmail());
        dto.setGender(user.getGender());
        dto.setStatus(user.getStatus());
        dto.setMemberLevel(user.getMemberLevel());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setUpdatedAt(user.getUpdatedAt());
        dto.setLastLoginAt(user.getLastLoginAt());
        return dto;
    }

    /**
     * 批量转管理端出参。
     *
     * @param users 用户列表
     * @return DTO 列表
     */
    public static List<AdminUserResponse> toAdminUsers(List<User> users) {
        if (users == null || users.isEmpty()) {
            return Collections.emptyList();
        }
        return users.stream().map(UserConverter::toAdminUser).collect(Collectors.toList());
    }
}