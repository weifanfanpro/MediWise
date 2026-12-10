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
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 更新昵称、头像、性别、手机、邮箱等资料。
     *
     * @param request         当前请求
     * @param profileRequest  资料参数
     * @return 空响应
     */
    @PutMapping("/profile")
    public R<Void> updateProfile(HttpServletRequest request, @RequestBody UpdateProfileRequest profileRequest) {
        String userId = CurrentUser.id(request);
        userService.updateProfile(userId, profileRequest);
        return R.ok();
    }

    /**
     * 上传头像图片。
     *
     * @param request 当前请求
     * @param file    头像文件
     * @return 头像 URL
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