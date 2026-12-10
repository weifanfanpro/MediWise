package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.AdminLoginRequest;
import com.mediwise.entity.AdminAccount;
import com.mediwise.service.AdminAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端认证与管理员账号 HTTP 入口。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    @PostMapping("/login")
    public R<Map<String, Object>> login(@Valid @RequestBody AdminLoginRequest request) {
        return R.ok(adminAuthService.login(request));
    }

    @GetMapping("/verify")
    public R<Map<String, Object>> verify(@RequestHeader("Authorization") String auth) {
        return R.ok(adminAuthService.verify(auth));
    }

    @PostMapping("/bootstrap")
    public R<Void> bootstrap() {
        adminAuthService.bootstrap();
        return R.ok();
    }

    @PostMapping("/create")
    public R<Void> create(@RequestHeader("Authorization") String auth,
                          @RequestBody Map<String, String> body) {
        adminAuthService.create(auth, body);
        return R.ok();
    }

    @GetMapping("/list")
    public R<List<AdminAccount>> list() {
        return R.ok(adminAuthService.list());
    }

    @PostMapping("/{username}/status")
    public R<Void> updateStatus(@RequestHeader("Authorization") String auth,
                                @PathVariable String username,
                                @RequestBody Map<String, String> body) {
        adminAuthService.updateStatus(auth, username, body);
        return R.ok();
    }

    @DeleteMapping("/{username}")
    public R<Void> delete(@RequestHeader("Authorization") String auth,
                          @PathVariable String username) {
        adminAuthService.delete(auth, username);
        return R.ok();
    }
}