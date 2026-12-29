package com.mediwise.controller.app;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.result.R;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * App 公共药品库只读检索，前缀 {@code /api/app/medicine-library}。
 * <p>App 药品库只读接口：分页列表 / 关键词搜索 / 详情。需登录态。</p>
 * <p>不提供写入；资料由管理端维护，用户仅可检索后加入自己的药箱。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/medicine-library")
@RequiredArgsConstructor
public class MedicineLibraryController {

    /** 公共药品资料库只读检索服务 */
    private final MedicineLibraryService medicineLibraryService;

    /**
     * 分页查询公共药品库全量列表。
     *
     * @param page 查询参数：页码，从 1 起，默认 1
     * @param size 查询参数：每页条数，默认 20
     * @return MyBatis-Plus 分页结果（含 {@code records}、{@code total}、{@code current}、{@code size} 等）
     */
    @GetMapping("/list")
    public R<Page<MedicineLibrary>> list(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return R.ok(medicineLibraryService.list(page, size));
    }

    /**
     * 按关键词搜索公共药品库（匹配名称/通用名等字段，具体匹配规则见 Service）。
     *
     * @param keyword 查询参数：搜索关键词（Service 允许空值，空时按普通分页处理）
     * @param page    查询参数：页码，默认 1
     * @param size    查询参数：每页条数，默认 20
     * @return 匹配药品的分页结果
     */
    @GetMapping("/search")
    public R<Page<MedicineLibrary>> search(@RequestParam String keyword,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return R.ok(medicineLibraryService.search(keyword, page, size));
    }

    /**
     * 按主键查询药品库详情（用于加入药箱或说明书展示）。
     *
     * @param id 路径参数：药品库主键
     * @return 药品库条目详情
     * @throws com.mediwise.common.exception.BizException 条目不存在时抛出
     */
    @GetMapping("/{id}")
    public R<MedicineLibrary> getById(@PathVariable Long id) {
        return R.ok(medicineLibraryService.getById(id));
    }
}
