package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.dto.request.CreateReminderPlanRequest;
import com.mediwise.dto.request.TakeMedicineRequest;
import com.mediwise.entity.Reminder;
import com.mediwise.service.ReminderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/app/reminder")
@RequiredArgsConstructor
public class ReminderController {

    private final ReminderService reminderService;

    @PostMapping("/plan")
    public R<List<Reminder>> createPlan(HttpServletRequest request,
                                         @Valid @RequestBody CreateReminderPlanRequest planRequest) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(reminderService.createPlan(userId, planRequest));
    }

    @GetMapping("/list")
    public R<List<Reminder>> list(HttpServletRequest request,
                                   @RequestParam(required = false) String targetUserId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(reminderService.list(userId, targetUserId));
    }

    @GetMapping("/{id}")
    public R<Reminder> getById(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(reminderService.getById(userId, id));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        String userId = (String) request.getAttribute("userId");
        reminderService.delete(userId, id);
        return R.ok();
    }

    @PostMapping("/take")
    public R<Map<String, Object>> takeMedicine(HttpServletRequest request,
                                                @Valid @RequestBody TakeMedicineRequest takeRequest) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(reminderService.takeMedicine(userId, takeRequest));
    }

    @GetMapping("/drug-detail-rule")
    public R<List<Reminder>> getByUserMedicineId(HttpServletRequest request,
                                                  @RequestParam Long userMedicineId) {
        String userId = (String) request.getAttribute("userId");
        return R.ok(reminderService.getByUserMedicineId(userId, userMedicineId));
    }
}
