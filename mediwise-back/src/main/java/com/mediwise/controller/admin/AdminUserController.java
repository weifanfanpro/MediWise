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
 * <p>统一前缀 {@code /api/admin/users}，用于查询和管理 App 端注册用户。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    /** 管理端 App 用户管理服务 */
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
     * 修改用户账号状态。
     *
     * @param id   路径参数：用户主键
     * @param body 请求体：含 {@code status} 字段，取值为 {@code active} 或 {@code disabled}
     * @return 空响应
     * @throws com.mediwise.common.exception.BizException 用户不存在或状态值非法时抛出
     */
    @PostMapping("/{id}/status")
    public R<Void> updateStatus(@PathVariable String id,
                                @RequestBody Map<String, String> body) {
        adminUserService.updateStatus(id, body);
        return R.ok();
    }

    /**
     * 删除用户（按主键物理删除用户记录）。
     *
     * @param id 路径参数：用户主键
     * @return 空响应
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable String id) {
        adminUserService.delete(id);
        return R.ok();
    }
}
