package com.mediwise.controller.app;

/**
 * App 家人绑定与代管药箱，前缀 {@code /api/app/family}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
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

@RestController
@RequestMapping("/api/app/family")
@RequiredArgsConstructor
public class FamilyController {

    private final FamilyService familyService;

    @PostMapping("/bind")
    public R<Void> bind(HttpServletRequest request, @RequestBody BindFamilyRequest bindRequest) {
        String userId = CurrentUser.id(request);
        familyService.bind(userId, bindRequest.getTargetUserId());
        return R.ok();
    }

    @GetMapping("/relations")
    public R<List<FamilyRelationVO>> relations(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getRelations(userId));
    }

    @DeleteMapping("/unbind/{relationId}")
    public R<Void> unbind(HttpServletRequest request, @PathVariable Long relationId) {
        String userId = CurrentUser.id(request);
        familyService.unbind(userId, relationId);
        return R.ok();
    }

    @PostMapping("/pending")
    public R<Void> createPending(HttpServletRequest request,
                                  @Valid @RequestBody CreatePendingRequest pendingRequest) {
        String userId = CurrentUser.id(request);
        familyService.createPending(userId, pendingRequest);
        return R.ok();
    }

    @GetMapping("/pending/inbox")
    public R<List<FamilyPendingMedicine>> inbox(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getInbox(userId));
    }

    @GetMapping("/pending/sent")
    public R<List<FamilyPendingMedicine>> sent(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(familyService.getSent(userId));
    }

    @PostMapping("/pending/{id}/activate")
    public R<Void> activatePending(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        familyService.activatePending(userId, id);
        return R.ok();
    }

    @PostMapping("/pending/{id}/ignore")
    public R<Void> ignorePending(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        familyService.ignorePending(userId, id);
        return R.ok();
    }
}