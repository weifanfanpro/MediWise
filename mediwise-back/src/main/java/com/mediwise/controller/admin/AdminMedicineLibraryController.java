package com.mediwise.controller.admin;

import com.mediwise.common.result.R;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端药品库维护。
 * <p>{@code status} 表示是否已进知识库，由知识库入库标记，不再提供上下架开关。</p>
 *
 * @author mediwise
 * @date 2026/12/11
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

    /**
     * 手动纠正「是否在知识库」标记（一般由知识入库自动写入）。
     */
    @PostMapping("/{id}/knowledge-flag")
    public R<Void> markKnowledge(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Object raw = body.get("inKb");
        boolean inKb = raw instanceof Boolean ? (Boolean) raw : Boolean.parseBoolean(String.valueOf(raw));
        medicineLibraryService.markKnowledgeBase(id, inKb);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        medicineLibraryService.delete(id);
        return R.ok();
    }
}
