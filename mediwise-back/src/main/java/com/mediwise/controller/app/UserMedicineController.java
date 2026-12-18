package com.mediwise.controller.app;

/**
 * App 用户药箱，前缀 {@code /api/app/user-medicine}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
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

@RestController
@RequestMapping("/api/app/user-medicine")
@RequiredArgsConstructor
public class UserMedicineController {

    private final UserMedicineService userMedicineService;

    @PostMapping
    public R<UserMedicine> add(HttpServletRequest request, @Valid @RequestBody AddMedicineRequest addRequest) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.add(userId, addRequest));
    }

    /** 从平台药品库加入药箱（已存在则返回已有条目）。 */
    @PostMapping("/from-library/{libraryId}")
    public R<UserMedicine> addFromLibrary(HttpServletRequest request, @PathVariable Long libraryId) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.addFromLibrary(userId, libraryId));
    }

    @GetMapping("/list")
    public R<List<UserMedicine>> list(HttpServletRequest request,
                                       @RequestParam(required = false) String targetUserId) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.list(userId, targetUserId));
    }

    /** 药箱详情（含 medicines 药档字段）。 */
    @GetMapping("/{id}")
    public R<UserMedicineDetailVO> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.getDetail(userId, id));
    }

    /** 更新药箱条目及关联药档。 */
    @PutMapping("/{id}")
    public R<UserMedicineDetailVO> update(HttpServletRequest request, @PathVariable Long id,
                                          @Valid @RequestBody UpdateUserMedicineRequest body) {
        String userId = CurrentUser.id(request);
        return R.ok(userMedicineService.update(userId, id, body));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = CurrentUser.id(request);
        userMedicineService.delete(userId, id);
        return R.ok();
    }
}