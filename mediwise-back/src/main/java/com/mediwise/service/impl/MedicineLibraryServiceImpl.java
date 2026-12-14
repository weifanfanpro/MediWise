package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

import static com.mediwise.common.constant.AppConstants.LIB_STATUS_IN_KB;
import static com.mediwise.common.constant.AppConstants.LIB_STATUS_NOT_IN_KB;

/**
 * 公共药品资料库服务实现：App 只读检索与管理端写入。
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Service
@RequiredArgsConstructor
public class MedicineLibraryServiceImpl implements MedicineLibraryService {

    private final MedicineLibraryMapper medicineLibraryMapper;

    @Override
    public Page<MedicineLibrary> list(int page, int size) {
        return medicineLibraryMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<MedicineLibrary>()
                        .orderByDesc(MedicineLibrary::getUpdatedAt));
    }

    @Override
    public Page<MedicineLibrary> search(String keyword, int page, int size) {
        LambdaQueryWrapper<MedicineLibrary> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(MedicineLibrary::getTradeName, kw)
                    .or()
                    .like(MedicineLibrary::getGenericName, kw)
                    .or()
                    .like(MedicineLibrary::getIndication, kw)
                    .or()
                    .like(MedicineLibrary::getApprovalNumber, kw)
                    .or()
                    .like(MedicineLibrary::getDosageSummary, kw));
        }
        wrapper.orderByDesc(MedicineLibrary::getUpdatedAt);
        return medicineLibraryMapper.selectPage(new Page<>(page, size), wrapper);
    }

    @Override
    public MedicineLibrary getById(Long id) {
        MedicineLibrary library = medicineLibraryMapper.selectById(id);
        if (library == null) {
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
        if (!StringUtils.hasText(body.getTradeName())) {
            throw new BizException("药品商品名称不能为空");
        }
        normalizeBeforeSave(body);
        LocalDateTime now = LocalDateTime.now();
        if (body.getId() != null) {
            // 更新时不覆盖知识库入驻标记（由入库流程维护）
            MedicineLibrary existing = medicineLibraryMapper.selectById(body.getId());
            if (existing == null) {
                throw new BizException("药品不存在");
            }
            body.setStatus(existing.getStatus());
            body.setUpdatedAt(now);
            medicineLibraryMapper.updateById(body);
        } else {
            body.setCreatedAt(now);
            body.setUpdatedAt(now);
            if (!StringUtils.hasText(body.getStatus())) {
                body.setStatus(LIB_STATUS_NOT_IN_KB);
            }
            medicineLibraryMapper.insert(body);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void markKnowledgeBase(Long id, boolean inKb) {
        MedicineLibrary drug = medicineLibraryMapper.selectById(id);
        if (drug == null) {
            throw new BizException("药品不存在");
        }
        drug.setStatus(inKb ? LIB_STATUS_IN_KB : LIB_STATUS_NOT_IN_KB);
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

    /**
     * 保存前补齐：是否国药、空分类时按批准文号字母推断。
     */
    private static void normalizeBeforeSave(MedicineLibrary body) {
        String approval = body.getApprovalNumber();
        if (body.getIsNationalDrug() == null) {
            body.setIsNationalDrug(ApprovalNumberUtil.isNationalDrug(approval));
        }
        if (!StringUtils.hasText(body.getCategory())) {
            body.setCategory(ApprovalNumberUtil.inferCategory(approval));
        }
        if (body.getIsQuantifiable() == null) {
            body.setIsQuantifiable(Boolean.FALSE);
        }
        if (body.getGenericName() == null) {
            body.setGenericName("");
        }
    }
}
