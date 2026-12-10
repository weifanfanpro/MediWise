package com.mediwise.controller.app;

/**
 * App 公共药品库只读检索，前缀 {@code /api/app/medicine-library}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.result.R;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * App 药品库只读接口：列表 / 搜索 / 详情。
 * <p>不提供写入；资料由管理端维护，用户仅可检索后加入自己的药箱。</p>
 */
@RestController
@RequestMapping("/api/app/medicine-library")
@RequiredArgsConstructor
public class MedicineLibraryController {

    private final MedicineLibraryService medicineLibraryService;

    @GetMapping("/list")
    public R<Page<MedicineLibrary>> list(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(medicineLibraryService.list(page, size));
    }

    @GetMapping("/search")
    public R<Page<MedicineLibrary>> search(@RequestParam String keyword,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return R.ok(medicineLibraryService.search(keyword, page, size));
    }

    @GetMapping("/{id}")
    public R<MedicineLibrary> getById(@PathVariable Long id) {
        return R.ok(medicineLibraryService.getById(id));
    }
}