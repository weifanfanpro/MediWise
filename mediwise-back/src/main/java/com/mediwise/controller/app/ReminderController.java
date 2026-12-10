package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.dto.response.ReminderResponse;
import com.mediwise.service.ReminderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * App 端用药提醒接口，前缀 {@code /api/app/reminder}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/reminder")
@RequiredArgsConstructor
public class ReminderController {

    private final ReminderService reminderService;

    /**
     * 创建 / 覆盖某药箱条目的提醒计划。
     *
     * @param request     当前请求
     * @param planRequest 计划参数
     * @return 生成的提醒列表
     */
    @PostMapping("/plan")
    public R<List<ReminderResponse>> createPlan(HttpServletRequest request,
                                                @Valid @RequestBody CreateReminderPlanRequest planRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.createPlan(userId, planRequest));
    }

    /**
     * 提醒列表（本人或家人）。
     *
     * @param request      当前请求
     * @param targetUserId 可选家人用户 id
     * @return 提醒列表
     */
    @GetMapping("/list")
    public R<List<ReminderResponse>> list(HttpServletRequest request,
                                          @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.list(userId, targetUserId));
    }

    /**
     * 提醒详情。
     *
     * @param request 当前请求
     * @param id      提醒 id
     * @return 提醒出参
     */
    @GetMapping("/{id}")
    public R<ReminderResponse> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.getById(userId, id));
    }

    /**
     * 删除提醒。
     *
     * @param request 当前请求
     * @param id      提醒 id
     * @return 空响应
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        reminderService.delete(userId, id);
        return R.ok();
    }

    /**
     * 服药打卡。
     *
     * @param request     当前请求
     * @param takeRequest 打卡参数
     * @return 积分等结果
     */
    @PostMapping("/take")
    public R<Map<String, Object>> takeMedicine(HttpServletRequest request,
                                                @Valid @RequestBody TakeMedicineRequest takeRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.takeMedicine(userId, takeRequest));
    }

    /**
     * 按药箱条目查询关联提醒（药品详情页规则）。
     *
     * @param request         当前请求
     * @param userMedicineId  药箱条目 id
     * @return 提醒列表
     */
    @GetMapping("/drug-detail-rule")
    public R<List<ReminderResponse>> getByUserMedicineId(HttpServletRequest request,
                                                         @RequestParam Long userMedicineId) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.getByUserMedicineId(userId, userMedicineId));
    }
}