package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

/**
 * App 用户资料接口，前缀 {@code /api/app/user}。
 * <p>需登录态，仅能修改或上传当前登录用户本人的资料与头像。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/user")
@RequiredArgsConstructor
public class UserController {

    /** 用户资料维护服务 */
    private final UserService userService;

    /**
     * 更新昵称、头像、性别、手机、邮箱等资料（仅修改当前登录用户）。
     *
     * @param request        当前请求
     * @param profileRequest 请求体：资料参数（非空字段按 Service 规则更新）
     * @return 空响应
     */
    @PutMapping("/profile")
    public R<Void> updateProfile(HttpServletRequest request, @RequestBody UpdateProfileRequest profileRequest) {
        String userId = CurrentUser.id(request);
        userService.updateProfile(userId, profileRequest);
        return R.ok();
    }

    /**
     * 上传头像图片（存入 MinIO 头像桶并返回 URL；需随资料更新接口保存后才写入用户头像字段）。
     *
     * @param request 当前请求
     * @param file    表单文件参数 {@code file}：头像图片文件
     * @return {@code data} 含 {@code url}（头像访问地址）
     * @throws com.mediwise.common.exception.BizException 图片为空、类型非法或超出大小限制时抛出
     */
    @PostMapping("/avatar")
    public R<Map<String, String>> uploadAvatar(HttpServletRequest request, @RequestParam("file") MultipartFile file) {
        String userId = CurrentUser.id(request);
        String url = userService.uploadAvatar(userId, file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }
}
