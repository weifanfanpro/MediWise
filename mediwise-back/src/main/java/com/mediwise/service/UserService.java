package com.mediwise.service;

import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.entity.User;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户资料服务：查询、修改昵称头像。
 *
 * @author mediwise
 * @date 2026/12/08
 */
public interface UserService {

    /**
     * 按用户主键查询用户。
     * <p>返回值会直接作为接口响应，实现需保证密码哈希字段已置空。</p>
     *
     * @param userId 用户主键（格式为 {@code app_<账号>}）
     * @return 用户实体
     * @throws com.mediwise.common.exception.BizException 用户不存在时抛出
     */
    User getUserById(String userId);

    /**
     * 修改用户资料：昵称、头像、性别，传 null 表示不修改。
     *
     * @param userId  用户主键
     * @param request 资料修改请求
     */
    void updateProfile(String userId, UpdateProfileRequest request);

    /**
     * 上传头像并回写到用户资料。
     *
     * @param userId 用户主键
     * @param file   头像图片
     * @return 可访问的头像 URL
     */
    String uploadAvatar(String userId, MultipartFile file);
}
