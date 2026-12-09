package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.entity.UserMedicine;
import com.mediwise.service.UserMedicineService;
import com.mediwise.vo.UserMedicineDetailVO;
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
        String userId = (String) request.getAttribute("userId");
        return R.ok(userMedicineService.add(userId, addRequest));
    }

    @GetMapping("/list")
    public R<List<UserMedicine>> list(HttpServletRequest request,
                                       @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(userMedicineService.list(userId, targetUserId));
    }

    /** 药箱详情（含 medicines 药档字段）。 */
    @GetMapping("/{id}")
    public R<UserMedicineDetailVO> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(userMedicineService.getDetail(userId, id));
    }

    /** 更新药箱条目及关联药档。 */
    @PutMapping("/{id}")
    public R<UserMedicineDetailVO> update(HttpServletRequest request, @PathVariable Long id,
                                          @Valid @RequestBody UpdateUserMedicineRequest body) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(userMedicineService.update(userId, id, body));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        userMedicineService.delete(userId, id);
        return R.ok();
    }
}
