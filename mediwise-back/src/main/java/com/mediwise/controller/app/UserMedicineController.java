package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.entity.UserMedicine;
import com.mediwise.service.UserMedicineService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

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

    @GetMapping("/{id}")
    public R<UserMedicine> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(userMedicineService.getById(userId, id));
    }

    @PutMapping("/{id}")
    public R<Void> update(HttpServletRequest request, @PathVariable Long id,
                           @RequestBody Map<String, Object> fields) {
        String userId = (String) request.getAttribute("userId");
        userMedicineService.update(userId, id, fields);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        userMedicineService.delete(userId, id);
        return R.ok();
    }
}
