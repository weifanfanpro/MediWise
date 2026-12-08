package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.UpdateProfileRequest;
import com.mediwise.entity.User;
import com.mediwise.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/app/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PutMapping("/profile")
    public R<Void> updateProfile(HttpServletRequest request, @RequestBody UpdateProfileRequest profileRequest) {
        String userId = (String) request.getAttribute("userId");
        userService.updateProfile(userId, profileRequest);
        return R.ok();
    }

    @PostMapping("/avatar")
    public R<Map<String, String>> uploadAvatar(HttpServletRequest request, @RequestParam("file") MultipartFile file) {
        String userId = (String) request.getAttribute("userId");
        String url = userService.uploadAvatar(userId, file);
        Map<String, String> data = new HashMap<>();
        data.put("url", url);
        return R.ok(data);
    }
}
