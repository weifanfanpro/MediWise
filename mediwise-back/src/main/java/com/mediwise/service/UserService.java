package com.mediwise.service;

import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.dto.response.UserProfileResponse;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户资料服务：个人资料查询、修改与头像上传回写。
 * <p>资料出参通过 {@code UserConverter} 转换，永不包含 {@code passwordHash} 等敏感字段；资料在 Redis 中有缓存，任何修改成功后同步清除缓存。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
public interface UserService {

    /**
     * 按用户主键查询用户资料。
     * <p>返回值不含 {@code passwordHash}，由 {@code UserConverter} 安全转换。</p>
     *
     * @param userId 用户主键（格式为 {@code app_<账号>}）
     * @return 用户资料出参（非 null）
     * @throws com.mediwise.common.exception.BizException 用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    UserProfileResponse getUserById(String userId);

    /**
     * 修改当前用户资料：昵称、头像、性别、电话、邮箱，传 null 表示不修改对应字段。
     * <p>电话与邮箱支持传空串 {@code ""} 清空（服务端会先去首尾空白）；昵称、头像、性别传 null 则保持原值。
     * 底层使用 LambdaUpdateWrapper 仅更新资料字段与 {@code updatedAt}，避免误覆盖密码哈希；成功后删除 Redis 资料缓存。</p>
     *
     * @param userId  当前登录用户主键
     * @param request 资料修改请求（各字段均为可选，null 表示保留原值）
     * @throws com.mediwise.common.exception.BizException 用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    void updateProfile(String userId, UpdateProfileRequest request);

    /**
     * 上传头像图片到 MinIO，并将返回的 URL 回写到用户资料表与清理缓存。
     * <p>执行顺序：先上传 MinIO 获取 URL（不校验用户是否存在），再校验用户存在性并仅更新 {@code avatarUrl} 与 {@code updatedAt}；
     * 若用户不存在而抛异常，已上传到 MinIO 的图片不会被自动删除。</p>
     *
     * @param userId 当前登录用户主键
     * @param file   头像图片文件
     * @return 已回写到用户资料中的可访问头像 URL
     * @throws com.mediwise.common.exception.BizException 文件为空、非图片类型或 MinIO 上传失败（由 {@code MinioUtil} 校验抛出），或用户不存在（{@code USER_NOT_FOUND}）时抛出
     */
    String uploadAvatar(String userId, MultipartFile file);
}
