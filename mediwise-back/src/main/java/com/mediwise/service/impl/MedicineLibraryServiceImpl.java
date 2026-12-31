package com.mediwise.service.impl;

import cn.hutool.core.io.IoUtil;
import cn.hutool.poi.excel.ExcelReader;
import cn.hutool.poi.excel.ExcelUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.util.ApprovalNumberUtil;
import com.mediwise.agent.workflow.service.MedicineNameIndexService;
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

    /** 公共药品资料库 Mapper */
    private final MedicineLibraryMapper medicineLibraryMapper;

    /** 药品名索引与内存快照服务，保存/删除药品后同步维护名称索引，避免重启才生效 */
    private final MedicineNameIndexService medicineNameIndexService;

    /**
     * {@inheritDoc}
     * <p>实现：按更新时间倒序分页查询全部资料库条目，不区分是否已入驻知识库（{@code in_kb} / {@code not_in_kb}）。</p>
     *
     * @param page 页码（从 1 起）
     * @param size 每页条数
     * @return 分页结果
     */
    @Override
    public Page<MedicineLibrary> list(int page, int size) {
        return medicineLibraryMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<MedicineLibrary>()
                        .orderByDesc(MedicineLibrary::getUpdatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：keyword 去首尾空格后非空时，对商品名称、通用名称、适应症、批准文号、用法用量摘要 5 个字段做 OR 模糊匹配（LIKE）；为空时查询全部，结果均按更新时间倒序。</p>
     *
     * @param keyword 关键词，可空
     * @param page    页码
     * @param size    每页条数
     * @return 分页结果
     */
    @Override
    public Page<MedicineLibrary> search(String keyword, int page, int size) {
        LambdaQueryWrapper<MedicineLibrary> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 多字段 OR 条件包裹在 and(...) 内，保证组合条件括号边界正确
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

    /**
     * {@inheritDoc}
     * <p>实现：按主键直接查询数据库，未查到记录时抛出业务异常。</p>
     *
     * @param id 药品库主键
     * @return 药品实体
     * @throws BizException 药品库条目不存在时抛出（LIBRARY_ITEM_NOT_FOUND）
     */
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
     * <p>实现：不带过滤条件查询整张资料库表，包含所有知识库入驻状态的条目。</p>
     *
     * @return 全部药品资料库条目列表
     */
    @Override
    public List<MedicineLibrary> listAll() {
        return medicineLibraryMapper.selectList(null);
    }

    /**
     * {@inheritDoc}
     * <p>实现：先校验商品名称与批准文号非空，并由批准文号统一推断是否国药与分类；id 非空时更新已有记录且强制保留库内原有的知识库入驻状态（status），
     * id 为 null 时新增记录并默认状态为 {@code not_in_kb}（若调用方已显式传入 status 则保留传入值）。</p>
     *
     * @param body 药品实体（tradeName、approvalNumber 必填；分类/是否国药由文号推断）
     * @throws BizException 商品名称为空、批准文号为空或待更新 id 在库中不存在时抛出
     */
    @Override
    public void save(MedicineLibrary body) {
        if (!StringUtils.hasText(body.getTradeName())) {
            throw new BizException(MEDICINE_PRODUCT_NAME_REQUIRED);
        }
        if (!StringUtils.hasText(body.getApprovalNumber())) {
            throw new BizException(APPROVAL_NUMBER_REQUIRED);
        }
        // 保存前统一规范化分类、是否国药及空值字段，不信任外部传入的推断字段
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
        // 主表落库成功后同步刷新名称索引与内存快照（索引内部捕获异常，不回滚主表）
        medicineNameIndexService.upsertLibraryIndex(body);
    }

    /**
     * {@inheritDoc}
     * <p>实现：将状态更新为 {@code in_kb} 或 {@code not_in_kb} 并刷新更新时间；仅修改资料库状态字段，不执行向量库实际写入。</p>
     *
     * @param id   药品主键
     * @param inKb true=已在知识库
     * @throws BizException 药品条目不存在时抛出（MEDICINE_NOT_FOUND）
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
     * <p>实现：按主键物理删除资料库记录；删除不存在的 id 不抛异常，且不联动清理外部知识库中的数据。</p>
     *
     * @param id 药品主键
     */
    @Override
    public void delete(Long id) {
        medicineLibraryMapper.deleteById(id);
        // 同步移除名称索引中的旧词条，防止已删药品继续被推荐进确认卡片
        medicineNameIndexService.removeLibraryIndex(id);
    }

    /**
     * {@inheritDoc}
     * <p>实现：校验文件非空且后缀为 .xlsx 或 .xls；使用 Hutool 读取首行之后的全部数据行，逐行映射并调用 {@link #save} 落库；
     * 单行校验或保存失败仅记入 {@code errors} 并继续处理后续行（本方法未声明事务，已成功导入的行不回滚），
     * 文件读取/解析失败或无数据行时抛出业务异常，finally 中关闭输入流。</p>
     *
     * @param file xlsx/xls
     * @return 包含 {@code success}（成功条数）、{@code failed}（失败条数）、{@code errors}（带 Excel 行号的错误原因列表）的 Map
     * @throws BizException 文件为空、格式非 xlsx/xls、无数据行或文件整体解析失败时抛出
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
            // 第 1 行为表头，数据行从 Excel 第 2 行开始编号；批量导入期间合并内存快照重建
            int rowNum = 1;
            medicineNameIndexService.beginBatchUpdate();
            try {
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
                        // 单行处理失败收集原因后继续导入剩余行，不中断整批任务
                        errors.add("第 " + rowNum + " 行：" + e.getMessage());
                    }
                }
            } finally {
                medicineNameIndexService.endBatchUpdate();
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            // 文件级读取或解析异常记录 warn 日志并统一转换为业务异常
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

    /**
     * 将 Excel 行（中文表头或兼容英文键）映射为药品资料库实体。
     * <p>多个候选表头按优先级匹配；数值与布尔字段做容错转换，非法频次忽略解析失败并保持 null。</p>
     *
     * @param row Excel 单行数据（键为表头名称，值为单元格内容）
     * @return 映射后的药品实体，未映射到的字段保持默认 null
     */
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

        // 每日次数剔除非数字字符后转整数，解析失败则忽略并保持 null
        String freq = cell(row, "每日次数", "dailyFrequency");
        if (StringUtils.hasText(freq)) {
            try {
                body.setDailyFrequency(Integer.parseInt(freq.replaceAll("[^0-9]", "")));
            } catch (NumberFormatException ignored) {
                // 频次无法解析为数字时忽略，保持字段为 null
            }
        }
        // “是否国药”支持 是/true/1/Y 等写法，空值则不设置
        String national = cell(row, "是否国药", "isNationalDrug");
        if (StringUtils.hasText(national)) {
            body.setIsNationalDrug("是".equals(national) || "true".equalsIgnoreCase(national)
                    || "1".equals(national) || "Y".equalsIgnoreCase(national));
        }
        // “能否量化”支持 能/是/true/1 等写法，空值则不设置
        String quant = cell(row, "能否量化", "isQuantifiable");
        if (StringUtils.hasText(quant)) {
            body.setIsQuantifiable("能".equals(quant) || "是".equals(quant)
                    || "true".equalsIgnoreCase(quant) || "1".equals(quant));
        }
        return body;
    }

    /**
     * 按候选表头顺序读取单元格字符串值，返回首个非空白且不为字面量 "null" 的修剪后内容。
     *
     * @param row  Excel 行数据
     * @param keys 候选表头键名，按优先级依次尝试
     * @return 匹配到的字符串值，所有候选键均未命中时返回 null
     */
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
     * <p>同时将是否量化默认置为 false（若未传），通用名称为 null 时归一为空串；推断分类为空时回退为“其他”。</p>
     *
     * @param body 待保存的药品实体（直接原地修改字段）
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
