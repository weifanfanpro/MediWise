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
 * <p>统一前缀 {@code /api/admin/auth}；管理端接口不经 App JWT 拦截器，账号维护操作在 Service 内校验管理员会话与超级管理员角色。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    /** 管理端认证与管理员账号维护服务 */
    private final AdminAuthService adminAuthService;

    /**
     * 管理员登录（公开接口，无需预先携带 token）。
     *
     * @param request 登录请求体（用户名、密码，经 {@code @Valid} 校验）
     * @return {@code data} 含 token、role、username；凭据错误或账号禁用时返回业务失败
     * @throws com.mediwise.common.exception.BizException 用户名或密码错误、账号被禁用时抛出
     */
    @PostMapping("/login")
    public R<Map<String, Object>> login(@Valid @RequestBody AdminLoginRequest request) {
        return R.ok(adminAuthService.login(request));
    }

    /**
     * 校验管理端 token 是否有效。
     *
     * @param auth 请求头 {@code Authorization}（可带 {@code Bearer } 前缀）
     * @return {@code data} 含 username、role
     * @throws com.mediwise.common.exception.BizException token 无效或已过期时抛出
     */
    @GetMapping("/verify")
    public R<Map<String, Object>> verify(@RequestHeader("Authorization") String auth) {
        return R.ok(adminAuthService.verify(auth));
    }

    /**
     * 首次部署引导：仅当系统中尚无任何管理员时创建默认超级管理员。
     *
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 已存在管理员账号时抛出
     */
    @PostMapping("/bootstrap")
    public R<Void> bootstrap() {
        adminAuthService.bootstrap();
        return R.ok();
    }

    /**
     * 创建管理员账号（仅超级管理员可操作）。
     *
     * @param auth 操作者请求头 {@code Authorization}
     * @param body 请求体：{@code username}、{@code password}、可选 {@code role}（默认 operator）
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 未登录、非超级管理员、用户名重复或参数不合法时抛出
     */
    @PostMapping("/create")
    public R<Void> create(@RequestHeader("Authorization") String auth,
                          @RequestBody Map<String, String> body) {
        adminAuthService.create(auth, body);
        return R.ok();
    }

    /**
     * 查询全部管理员账号列表。
     *
     * @return 管理员账号列表
     */
    @GetMapping("/list")
    public R<List<AdminAccount>> list() {
        return R.ok(adminAuthService.list());
    }

    /**
     * 启用或禁用指定管理员账号（仅超级管理员可操作）。
     *
     * @param auth     操作者请求头 {@code Authorization}
     * @param username 路径参数：目标管理员登录名
     * @param body     请求体：{@code status}，取值为 {@code enabled} 或 {@code disabled}
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 未登录、非超级管理员、目标不存在或状态值非法时抛出
     */
    @PostMapping("/{username}/status")
    public R<Void> updateStatus(@RequestHeader("Authorization") String auth,
                                @PathVariable String username,
                                @RequestBody Map<String, String> body) {
        adminAuthService.updateStatus(auth, username, body);
        return R.ok();
    }

    /**
     * 删除指定管理员账号（仅超级管理员可操作）。
     *
     * @param auth     操作者请求头 {@code Authorization}
     * @param username 路径参数：目标管理员登录名
     * @return 空成功响应
     * @throws com.mediwise.common.exception.BizException 未登录或非超级管理员时抛出
     */
    @DeleteMapping("/{username}")
    public R<Void> delete(@RequestHeader("Authorization") String auth,
                          @PathVariable String username) {
        adminAuthService.delete(auth, username);
        return R.ok();
    }
}
