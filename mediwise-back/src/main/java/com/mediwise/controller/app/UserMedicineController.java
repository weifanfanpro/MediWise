package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.entity.UserMedicine;
import com.mediwise.service.UserMedicineService;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.response.UserMedicineDetailVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * App 用户药箱，前缀 {@code /api/app/user-medicine}。
 * <p>需登录态。药箱条目 {@code user_medicines} 与扫药档案 {@code medicines} 关联同步；涉及 {@code targetUserId} 时需已绑定家人关系。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/user-medicine")
@RequiredArgsConstructor
public class UserMedicineController {

    /** 用户药箱增删改查及药档同步服务 */
    private final UserMedicineService userMedicineService;

    /**
     * 向药箱添加药品。
     * <p>{@code request.targetUserId} 非空且与操作人已建立家人关系时，加入对方药箱；否则加入本人药箱。</p>
     *
     * @param request    当前请求
     * @param addRequest 请求体：药品档案关联、余量、用法用量及可选目标家人 ID 等（经 {@code @Valid} 校验）
     * @return 新增成功的药箱条目
     */
    @PostMapping
    public R<UserMedicine> add(HttpServletRequest request, @Valid @RequestBody AddMedicineRequest addRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.add(userId, addRequest));
    }

    /**
     * 从平台公共药品库加入本人药箱（幂等：同药品已存在时直接返回已有条目，不重复新增）。
     *
     * @param request   当前请求
     * @param libraryId 路径参数：公共药品库主键（{@code medicine_library.id}）
     * @return 药箱条目（新建或已有）
     */
    @PostMapping("/from-library/{libraryId}")
    public R<UserMedicine> addFromLibrary(HttpServletRequest request, @PathVariable Long libraryId) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.addFromLibrary(userId, libraryId));
    }

    /**
     * 查询药箱列表（本人或已绑定家人）。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID；为空或等于本人时查本人药箱
     * @return 药箱条目列表
     */
    @GetMapping("/list")
    public R<List<UserMedicine>> list(HttpServletRequest request,
                                       @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.list(userId, targetUserId));
    }

    /**
     * 药箱详情（含关联 {@code medicines} 药档字段），带归属校验。
     *
     * @param request 当前请求
     * @param id      路径参数：药箱条目主键（{@code user_medicines.id}）
     * @return 药箱详情 VO
     */
    @GetMapping("/{id}")
    public R<UserMedicineDetailVO> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.getDetail(userId, id));
    }

    /**
     * 更新药箱条目并同步更新关联的药档字段，带归属校验。
     *
     * @param request 当前请求
     * @param id      路径参数：药箱条目主键
     * @param body    请求体：药箱余量/规则及药档字段更新内容（经 {@code @Valid} 校验）
     * @return 更新后的药箱详情 VO
     */
    @PutMapping("/{id}")
    public R<UserMedicineDetailVO> update(HttpServletRequest request, @PathVariable Long id,
                                          @Valid @RequestBody UpdateUserMedicineRequest body) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.update(userId, id, body));
    }

    /**
     * 从药箱移除药品条目（按用户与条目归属处理）。
     *
     * @param request 当前请求
     * @param id      路径参数：药箱条目主键
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        userMedicineService.delete(userId, id);
        return R.ok();
    }
}
