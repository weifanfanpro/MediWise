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
 * <p>需登录态。查看类接口支持已绑定家人代查（{@code targetUserId} 或归属人授权），创建计划与删除仅限提醒归属人本人。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/reminder")
@RequiredArgsConstructor
public class ReminderController {

    /** 用药提醒计划与服药打卡服务 */
    private final ReminderService reminderService;

    /**
     * 创建 / 覆盖某药箱条目的提醒计划（先清理该药箱条目旧提醒及其打卡日志，再生成新提醒并回写用药规则摘要）。
     * <p>仅允许药箱条目归属人本人操作；事务执行。</p>
     *
     * @param request     当前请求
     * @param planRequest 请求体：{@code userMedicineId}、时间点/频次、剂量、重复规则与餐时等计划参数（经 {@code @Valid} 校验）
     * @return 本次生成的提醒列表
     * @throws com.mediwise.common.exception.BizException 药箱条目不存在或非本人药箱（无权操作他人药品）时抛出
     */
    @PostMapping("/plan")
    public R<List<ReminderResponse>> createPlan(HttpServletRequest request,
                                                @Valid @RequestBody CreateReminderPlanRequest planRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.createPlan(userId, planRequest));
    }

    /**
     * 提醒列表（本人或已绑定家人），按提醒时间升序排列。
     *
     * @param request      当前请求
     * @param targetUserId 可选查询参数：家人用户 ID；为空或等于本人时查本人提醒
     * @return 提醒列表
     */
    @GetMapping("/list")
    public R<List<ReminderResponse>> list(HttpServletRequest request,
                                          @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.list(userId, targetUserId));
    }

    /**
     * 提醒详情（本人直接可查；非本人需与归属人存在已绑定的家人关系）。
     *
     * @param request 当前请求
     * @param id      路径参数：提醒主键
     * @return 提醒出参
     * @throws com.mediwise.common.exception.BizException 提醒不存在时抛出
     */
    @GetMapping("/{id}")
    public R<ReminderResponse> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.getById(userId, id));
    }

    /**
     * 删除提醒及其关联打卡日志（仅限提醒归属人本人，事务执行）。
     *
     * @param request 当前请求
     * @param id      路径参数：提醒主键
     * @return 空响应
     * @throws com.mediwise.common.exception.BizException 提醒不存在或非本人提醒（无权删除）时抛出
     */
    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        reminderService.delete(userId, id);
        return R.ok();
    }

    /**
     * 服药打卡（仅限本人提醒、限当天日期且在打卡时间窗口内；重复打卡幂等返回不重复加分）。
     * <p>首次打卡成功写入打卡日志，扣减药箱可量化药品余量（余量解析失败仅记日志不回滚），并奖励积分。</p>
     *
     * @param request     当前请求
     * @param takeRequest 请求体：{@code reminderId} 提醒 ID、可选 {@code date}（打卡日期，默认今天）等（经 {@code @Valid} 校验）
     * @return {@code data} 含 {@code ok}、{@code pointsDelta}（本次新增积分，重复打卡为 0，首次为奖励值）、{@code pointsBalance}（当前积分余额）
     * @throws com.mediwise.common.exception.BizException 提醒不存在、非本人提醒、打卡日期非今天或不在允许打卡时间窗口内时抛出
     */
    @PostMapping("/take")
    public R<Map<String, Object>> takeMedicine(HttpServletRequest request,
                                                @Valid @RequestBody TakeMedicineRequest takeRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.takeMedicine(userId, takeRequest));
    }

    /**
     * 按药箱条目查询关联提醒（药品详情页规则展示，带药箱归属校验）。
     *
     * @param request         当前请求
     * @param userMedicineId  查询参数：药箱条目主键
     * @return 该药箱条目下的提醒列表
     */
    @GetMapping("/drug-detail-rule")
    public R<List<ReminderResponse>> getByUserMedicineId(HttpServletRequest request,
                                                         @RequestParam Long userMedicineId) {
        String userId = CurrentUser.id(request);
        return R.ok(reminderService.getByUserMedicineId(userId, userMedicineId));
    }
}
