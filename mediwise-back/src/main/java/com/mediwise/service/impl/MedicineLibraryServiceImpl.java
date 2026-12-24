package com.mediwise.service.impl;

import cn.hutool.core.io.IoUtil;
import cn.hutool.poi.excel.ExcelReader;
import cn.hutool.poi.excel.ExcelUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import com.mediwise.service.MedicineLibraryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mediwise.common.constant.AppConstants.LIB_STATUS_IN_KB;
import static com.mediwise.common.constant.AppConstants.LIB_STATUS_NOT_IN_KB;
import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 公共药品资料库服务实现：App 只读检索与管理端写入。
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Slf4j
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
            throw new BizException(LIBRARY_ITEM_NOT_FOUND);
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
            throw new BizException(MEDICINE_PRODUCT_NAME_REQUIRED);
        }
        if (!StringUtils.hasText(body.getApprovalNumber())) {
            throw new BizException(APPROVAL_NUMBER_REQUIRED);
        }
        normalizeBeforeSave(body);
        LocalDateTime now = LocalDateTime.now();
        if (body.getId() != null) {
            // 更新时不覆盖知识库入驻标记（由入库流程维护）
            MedicineLibrary existing = medicineLibraryMapper.selectById(body.getId());
            if (existing == null) {
                throw new BizException(MEDICINE_NOT_FOUND);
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
            throw new BizException(MEDICINE_NOT_FOUND);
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
     * {@inheritDoc}
     */
    @Override
    public Map<String, Object> importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(EXCEL_FILE_REQUIRED);
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            throw new BizException(EXCEL_FORMAT_UNSUPPORTED);
        }

        int success = 0;
        List<String> errors = new ArrayList<>();
        InputStream in = null;
        try {
            in = file.getInputStream();
            ExcelReader reader = ExcelUtil.getReader(in);
            List<Map<String, Object>> rows = reader.readAll();
            if (rows == null || rows.isEmpty()) {
                throw new BizException(EXCEL_NO_ROWS);
            }
            int rowNum = 1;
            for (Map<String, Object> row : rows) {
                rowNum++;
                try {
                    MedicineLibrary body = mapExcelRow(row);
                    if (!StringUtils.hasText(body.getTradeName())) {
                        errors.add("第 " + rowNum + " 行：商品名称为空，已跳过");
                        continue;
                    }
                    if (!StringUtils.hasText(body.getApprovalNumber())) {
                        errors.add("第 " + rowNum + " 行：批准文号为空，已跳过");
                        continue;
                    }
                    save(body);
                    success++;
                } catch (Exception e) {
                    errors.add("第 " + rowNum + " 行：" + e.getMessage());
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("药品库 Excel 导入失败: {}", e.getMessage());
            throw new BizException(EXCEL_PARSE_FAILED);
        } finally {
            IoUtil.close(in);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("success", success);
        result.put("failed", errors.size());
        result.put("errors", errors);
        return result;
    }

    /** 中文表头映射到实体字段。 */
    private static MedicineLibrary mapExcelRow(Map<String, Object> row) {
        MedicineLibrary body = new MedicineLibrary();
        body.setTradeName(cell(row, "商品名称", "药品商品名称", "tradeName", "药品名称", "名称"));
        body.setGenericName(cell(row, "通用名称", "药品通用名称", "genericName"));
        body.setApprovalNumber(cell(row, "批准文号", "approvalNumber"));
        body.setManufacturer(cell(row, "生产单位", "生产厂家", "manufacturer"));
        body.setIndication(cell(row, "适应症", "indication"));
        body.setDosageSummary(cell(row, "用法用量摘要", "用法用量", "dosageSummary"));
        body.setDoseText(cell(row, "单次用量", "单次用量描述", "doseText"));
        body.setTotalAmountText(cell(row, "药品总量", "总量", "totalAmountText"));
        body.setUsageMethod(cell(row, "用药方式", "usageMethod"));
        body.setMealTiming(cell(row, "餐时", "mealTiming"));
        body.setSuggestedSlots(cell(row, "建议使用时段", "suggestedSlots"));
        body.setWarnings(cell(row, "注意事项", "warnings"));
        body.setContraindications(cell(row, "禁忌", "contraindications"));
        body.setCategory(cell(row, "分类", "category"));

        String freq = cell(row, "每日次数", "dailyFrequency");
        if (StringUtils.hasText(freq)) {
            try {
                body.setDailyFrequency(Integer.parseInt(freq.replaceAll("[^0-9]", "")));
            } catch (NumberFormatException ignored) {
                // ignore
            }
        }
        String national = cell(row, "是否国药", "isNationalDrug");
        if (StringUtils.hasText(national)) {
            body.setIsNationalDrug("是".equals(national) || "true".equalsIgnoreCase(national)
                    || "1".equals(national) || "Y".equalsIgnoreCase(national));
        }
        String quant = cell(row, "能否量化", "isQuantifiable");
        if (StringUtils.hasText(quant)) {
            body.setIsQuantifiable("能".equals(quant) || "是".equals(quant)
                    || "true".equalsIgnoreCase(quant) || "1".equals(quant));
        }
        return body;
    }

    private static String cell(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null) {
                String v = String.valueOf(row.get(key)).trim();
                if (StringUtils.hasText(v) && !"null".equalsIgnoreCase(v)) {
                    return v;
                }
            }
        }
        return null;
    }

    /**
     * 保存前：分类 / 是否国药一律由批准文号推断，不允许前端手填覆盖。
     */
    private static void normalizeBeforeSave(MedicineLibrary body) {
        String approval = body.getApprovalNumber();
        body.setIsNationalDrug(ApprovalNumberUtil.isNationalDrug(approval));
        String category = ApprovalNumberUtil.inferCategory(approval);
        body.setCategory(StringUtils.hasText(category) ? category : "其他");
        if (body.getIsQuantifiable() == null) {
            body.setIsQuantifiable(Boolean.FALSE);
        }
        if (body.getGenericName() == null) {
            body.setGenericName("");
        }
    }
}
