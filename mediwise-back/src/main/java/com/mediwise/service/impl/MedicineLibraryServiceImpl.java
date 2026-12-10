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

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公共药品资料库服务实现：App 只读检索与管理端写入。
 *
 * @author mediwise
 * @date 2026/12/10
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

    /**
     * {@inheritDoc}
     */
    @Override
    public List<MedicineLibrary> listAll() {
        return medicineLibraryMapper.selectList(null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void save(MedicineLibrary body) {
        if (body.getName() == null || body.getName().isBlank()) {
            throw new BizException("药品名称不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        if (body.getId() != null) {
            body.setUpdatedAt(now);
            medicineLibraryMapper.updateById(body);
        } else {
            body.setCreatedAt(now);
            body.setUpdatedAt(now);
            if (body.getStatus() == null) {
                body.setStatus("enabled");
            }
            medicineLibraryMapper.insert(body);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void updateStatus(Long id, String status) {
        MedicineLibrary drug = medicineLibraryMapper.selectById(id);
        if (drug == null) {
            throw new BizException("药品不存在");
        }
        if (!"enabled".equals(status) && !"disabled".equals(status)) {
            throw new BizException("无效的状态值");
        }
        drug.setStatus(status);
        drug.setUpdatedAt(LocalDateTime.now());
        medicineLibraryMapper.updateById(drug);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(Long id) {
        medicineLibraryMapper.deleteById(id);
    }

    private static LambdaQueryWrapper<MedicineLibrary> enabledWrapper() {
        return new LambdaQueryWrapper<MedicineLibrary>()
                .eq(MedicineLibrary::getStatus, "enabled");
    }
}
