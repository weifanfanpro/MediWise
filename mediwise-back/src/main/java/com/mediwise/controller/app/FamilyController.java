package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.BindFamilyRequest;
import com.mediwise.dto.request.CreatePendingRequest;
import com.mediwise.entity.FamilyPendingMedicine;
import com.mediwise.service.FamilyService;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.response.FamilyRelationVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * App 家人绑定与代管药箱，前缀 {@code /api/app/family}。
 * <p>需登录态。家人关系用于授权查看对方看板/药箱/提醒；「待激活药品草稿」由家人代录，需被代管人本人确认激活后才进入其药箱。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/family")
@RequiredArgsConstructor
public class FamilyController {

    /** 家人绑定与待激活药品流程服务 */
    private final FamilyService familyService;

    /**
     * 发起家人绑定，将当前用户与目标用户建立家庭代管关系。
     *
     * @param request     当前请求
     * @param bindRequest 请求体：{@code targetUserId} 为对方用户 ID
     * @return 空成功响应
     */
    @PostMapping("/bind")
    public R<Void> bind(HttpServletRequest request, @RequestBody BindFamilyRequest bindRequest) {
        String userId = CurrentUser.id(request);
        familyService.bind(userId, bindRequest.getTargetUserId());
        return R.ok();
    }

    /**
     * 查询当前用户已绑定的家人关系列表。
     *
     * @param request 当前请求
     * @return 家人关系 VO 列表（含对方信息与关系 ID）
     */
    @GetMapping("/relations")
    public R<List<FamilyRelationVO>> relations(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getRelations(userId));
    }

    /**
     * 解除家人绑定关系。
     *
     * @param request    当前请求
     * @param relationId 路径参数：关系主键（仅限本人参与的关系）
     * @return 空成功响应
     */
    @DeleteMapping("/unbind/{relationId}")
    public R<Void> unbind(HttpServletRequest request, @PathVariable Long relationId) {
        String userId = CurrentUser.id(request);
        familyService.unbind(userId, relationId);
        return R.ok();
    }

    /**
     * 为家人创建待激活药品草稿（代录药品，不立即写入对方药箱）。
     *
     * @param request       当前请求，当前用户为代录操作人
     * @param pendingRequest 请求体：目标家人与药品草稿内容（经 {@code @Valid} 校验）
     * @return 空成功响应
     */
    @PostMapping("/pending")
    public R<Void> createPending(HttpServletRequest request,
                                  @Valid @RequestBody CreatePendingRequest pendingRequest) {
        String userId = CurrentUser.id(request);
        familyService.createPending(userId, pendingRequest);
        return R.ok();
    }

    /**
     * 查询发给我的待激活药品草稿收件箱（当前用户作为被代管方）。
     *
     * @param request 当前请求
     * @return 待我确认的药品草稿列表
     */
    @GetMapping("/pending/inbox")
    public R<List<FamilyPendingMedicine>> inbox(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getInbox(userId));
    }

    /**
     * 查询我代家人创建并已发出的待激活药品记录。
     *
     * @param request 当前请求
     * @return 我发出的代管草稿列表
     */
    @GetMapping("/pending/sent")
    public R<List<FamilyPendingMedicine>> sent(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getSent(userId));
    }

    /**
     * 激活待激活药品草稿：被代管人确认后正式写入药箱。
     *
     * @param request 当前请求（须为草稿接收方/本人）
     * @param id      路径参数：待激活记录主键
     * @return 空成功响应
     */
    @PostMapping("/pending/{id}/activate")
    public R<Void> activatePending(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        familyService.activatePending(userId, id);
        return R.ok();
    }

    /**
     * 忽略待激活药品草稿（不写入药箱）。
     *
     * @param request 当前请求
     * @param id      路径参数：待激活记录主键
     * @return 空成功响应
     */
    @PostMapping("/pending/{id}/ignore")
    public R<Void> ignorePending(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        familyService.ignorePending(userId, id);
        return R.ok();
    }
}
