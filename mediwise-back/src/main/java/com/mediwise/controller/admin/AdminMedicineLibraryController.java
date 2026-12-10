package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端药品资料库维护：增删改、上下架。
 * <p>此为公共药品库唯一写入入口；App 用户不可写入。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/medicine-library")
@RequiredArgsConstructor
public class AdminMedicineLibraryController {

    private final MedicineLibraryService medicineLibraryService;

    @GetMapping("/list")
    public R<List<MedicineLibrary>> list() {
        return R.ok(medicineLibraryService.listAll());
    }

    @PostMapping
    public R<Void> save(@RequestBody MedicineLibrary body) {
        medicineLibraryService.save(body);
        return R.ok();
    }

    @PostMapping("/{id}/status")
    public R<Void> updateStatus(@PathVariable Long id,
                                @RequestBody Map<String, String> body) {
        medicineLibraryService.updateStatus(id, body.get("status"));
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        medicineLibraryService.delete(id);
        return R.ok();
    }
}