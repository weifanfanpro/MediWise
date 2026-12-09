package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.exception.BizException;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * App 端药品库：只读检索「已启用」条目。
 * 写入/上下架仅管理端 {@code /api/admin/medicine-library}。
 */
@Service
@RequiredArgsConstructor
public class MedicineLibraryServiceImpl implements MedicineLibraryService {

    private final MedicineLibraryMapper medicineLibraryMapper;

    @Override
    public Page<MedicineLibrary> list(int page, int size) {
        return medicineLibraryMapper.selectPage(
                new Page<>(page, size),
                enabledWrapper().orderByDesc(MedicineLibrary::getUpdatedAt));
    }

    @Override
    public Page<MedicineLibrary> search(String keyword, int page, int size) {
        LambdaQueryWrapper<MedicineLibrary> wrapper = enabledWrapper();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // status=enabled 且 (name|indication|dosage 模糊)
            wrapper.and(w -> w.like(MedicineLibrary::getName, kw)
                    .or()
                    .like(MedicineLibrary::getIndication, kw)
                    .or()
                    .like(MedicineLibrary::getDosageSummary, kw));
        }
        wrapper.orderByDesc(MedicineLibrary::getUpdatedAt);
        return medicineLibraryMapper.selectPage(new Page<>(page, size), wrapper);
    }

    @Override
    public MedicineLibrary getById(Long id) {
        MedicineLibrary library = medicineLibraryMapper.selectById(id);
        // 停用条目对用户不可见，避免绕过列表直链访问
        if (library == null || !"enabled".equals(library.getStatus())) {
            throw new BizException("药品库条目不存在");
        }
        return library;
    }

    private static LambdaQueryWrapper<MedicineLibrary> enabledWrapper() {
        return new LambdaQueryWrapper<MedicineLibrary>()
                .eq(MedicineLibrary::getStatus, "enabled");
    }
}
