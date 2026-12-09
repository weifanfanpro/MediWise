package com.mediwise.controller.admin;

import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 管理端药品资料库维护：增删改、上下架。
 * <p>此为公共药品库唯一写入入口；App 用户不可写入。</p>
 */
@RestController
@RequestMapping("/api/admin/medicine-library")
@RequiredArgsConstructor
public class AdminMedicineLibraryController {

    private final MedicineLibraryMapper libraryMapper;

    @GetMapping("/list")
    public R<List<MedicineLibrary>> list() {
        return R.ok(libraryMapper.selectList(null));
    }

    @PostMapping
    public R<Void> save(@RequestBody MedicineLibrary body) {
        if (body.getName() == null || body.getName().isBlank()) {
            throw new BizException("药品名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        if (body.getId() != null) {
            body.setUpdatedAt(now);
            libraryMapper.updateById(body);
        } else {
            body.setCreatedAt(now);
            body.setUpdatedAt(now);
            if (body.getStatus() == null) body.setStatus("enabled");
            libraryMapper.insert(body);
        }
        return R.ok();
    }

    @PostMapping("/{id}/status")
    public R<Void> updateStatus(@PathVariable Long id,
                                @RequestBody Map<String, String> body) {
        MedicineLibrary drug = libraryMapper.selectById(id);
        if (drug == null) {
            throw new BizException("药品不存在");
        }
        String newStatus = body.get("status");
        if (!"enabled".equals(newStatus) && !"disabled".equals(newStatus)) {
            throw new BizException("无效的状态值");
        }
        drug.setStatus(newStatus);
        drug.setUpdatedAt(LocalDateTime.now());
        libraryMapper.updateById(drug);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        libraryMapper.deleteById(id);
        return R.ok();
    }
}
