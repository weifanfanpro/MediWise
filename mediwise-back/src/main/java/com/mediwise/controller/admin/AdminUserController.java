package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.dto.response.AdminUserResponse;
import com.mediwise.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端 App 用户 HTTP 入口。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    /**
     * App 用户列表（不含密码哈希）。
     *
     * @return 用户列表
     */
    @GetMapping("/list")
    public R<List<AdminUserResponse>> list() {
        return R.ok(adminUserService.list());
    }

    /**
     * 修改用户状态。
     *
     * @param id   用户主键
     * @param body 含 status 字段
     * @return 空响应
     */
    @PostMapping("/{id}/status")
    public R<Void> updateStatus(@PathVariable String id,
                                @RequestBody Map<String, String> body) {
        adminUserService.updateStatus(id, body);
        return R.ok();
    }

    /**
     * 删除用户。
     *
     * @param id 用户主键
     * @return 空响应
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable String id) {
        adminUserService.delete(id);
        return R.ok();
    }
}