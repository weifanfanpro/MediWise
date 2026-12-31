package com.mediwise.agent.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.entity.MedicineLibrary;
import com.mediwise.mapper.MedicineLibraryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 药品说明结构化查询服务：直读 MySQL {@code medicine_library}，供 Handler 与 LangChain4j 工具共用。
 * <p>状态过滤说明：{@code medicine_library.status}（{@code in_kb} / {@code not_in_kb}）仅表示该药品是否已同步到
 * Qdrant 向量知识库，由知识库入库流程维护，<b>不是上下架或启用开关</b>（新增药品默认 {@code not_in_kb}）。
 * 因此本服务的查询不按 {@code status} 过滤，避免未入向量库的正常药品查不到。</p>
 * <p>安全约束：全部使用 MyBatis-Plus 参数化只读查询，不接收也不拼接任何外部传入的原生 SQL。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DrugKnowledgeQueryService {

    /** 单次候选查询允许返回的最大条数，防止外部传入过大 limit */
    private static final int MAX_LIMIT = 20;

    /** 药品名模糊索引服务，提供归一化、n-gram 和拼音召回 */
    private final MedicineNameIndexService medicineNameIndexService;
    /** 药品库 Mapper，执行参数化的 MySQL 只读查询 */
    private final MedicineLibraryMapper medicineLibraryMapper;

    /**
     * 搜索药品候选：优先复用药品名索引（归一化 + n-gram + 拼音模糊召回），
     * 未命中或数量不足时回退 MySQL 精确 / 包含查询（覆盖新入库尚未进索引的药品）。
     * 每次查询均从 MySQL 读取完整行数据。
     *
     * @param keyword 药名关键词（商品名 / 通用名 / 含剂型词）
     * @param limit   返回条数上限（1~20）
     * @return 候选药品列表（按索引得分排序，精确匹配优先，按主键去重）
     */
    public List<MedicineLibrary> searchDrugCandidates(String keyword, int limit) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        String kw = keyword.trim();
        int safeLimit = Math.min(MAX_LIMIT, Math.max(1, limit));

        LinkedHashMap<Long, MedicineLibrary> byId = new LinkedHashMap<>();
        try {
            List<MedicineLibrary> indexed = medicineNameIndexService.search(kw, safeLimit);
            if (indexed != null) {
                for (MedicineLibrary row : indexed) {
                    if (row != null && row.getId() != null) {
                        byId.putIfAbsent(row.getId(), row);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("药品名索引召回异常，回退 MySQL 查询: {}", e.getMessage());
        }

        // 内存索引已有至少 2 个候选（或已满足 limit）时不再执行前导通配 LIKE 全表扫描，减少数据库压力
        if (byId.size() < Math.min(2, safeLimit)) {
            List<MedicineLibrary> fallback = searchByNameInDb(kw, safeLimit, byId.keySet());
            for (MedicineLibrary row : fallback) {
                if (row != null && row.getId() != null) {
                    byId.putIfAbsent(row.getId(), row);
                }
            }
        }

        // stream.sorted 为稳定排序：同档内保留索引得分顺序，精确匹配档优先于包含匹配档
        return byId.values().stream()
                .sorted(Comparator.comparingInt(row -> matchRank(row, kw)))
                .limit(safeLimit)
                .toList();
    }

    /**
     * 按主键直读 MySQL 最新药品详情。
     *
     * @param libraryId 药品库主键
     * @return 药品记录；不存在或 id 为空时返回 null
     */
    public MedicineLibrary getDrugById(Long libraryId) {
        if (libraryId == null) {
            return null;
        }
        return medicineLibraryMapper.selectById(libraryId);
    }

    /**
     * 按药名直读 MySQL 最新药品详情：先商品名/通用名精确匹配，未命中再包含匹配第一条。
     *
     * @param drugName 药品名称（商品名或通用名）
     * @return 药品记录；未命中或名称为空时返回 null
     */
    public MedicineLibrary getDrugByName(String drugName) {
        if (!StringUtils.hasText(drugName)) {
            return null;
        }
        String name = drugName.trim();
        List<MedicineLibrary> exact = medicineLibraryMapper.selectList(
                new LambdaQueryWrapper<MedicineLibrary>()
                        .and(w -> w.eq(MedicineLibrary::getTradeName, name)
                                .or().eq(MedicineLibrary::getGenericName, name))
                        .orderByAsc(MedicineLibrary::getId)
                        .last("limit 1"));
        if (exact != null && !exact.isEmpty()) {
            return exact.get(0);
        }
        List<MedicineLibrary> like = medicineLibraryMapper.selectList(
                new LambdaQueryWrapper<MedicineLibrary>()
                        .and(w -> w.like(MedicineLibrary::getTradeName, name)
                                .or().like(MedicineLibrary::getGenericName, name))
                        .orderByAsc(MedicineLibrary::getId)
                        .last("limit 1"));
        return like == null || like.isEmpty() ? null : like.get(0);
    }

    /**
     * 判断药品记录是否包含至少一项可用说明书核心字段（避免仅有药名的空壳记录进入确认卡片让用户白点）。
     *
     * @param lib 药品库记录（可空）
     * @return 适应症、用法用量、单次用量、注意事项、禁忌中至少一项非空时返回 true
     */
    public static boolean hasUsableLabelFields(MedicineLibrary lib) {
        if (lib == null) {
            return false;
        }
        return StringUtils.hasText(lib.getIndication()) || StringUtils.hasText(lib.getDosageSummary())
                || StringUtils.hasText(lib.getDoseText()) || StringUtils.hasText(lib.getWarnings())
                || StringUtils.hasText(lib.getContraindications());
    }

    /**
     * 基于内存 AC 词典在文本中线性扫描抽取全部出现的药品词（多药抽取，零数据库查询、不拆重叠同名药）。
     *
     * @param text 用户输入文本（可空）
     * @return 命中的药品名列表（按出现顺序去重）
     */
    public List<String> extractDrugNamesInText(String text) {
        try {
            return medicineNameIndexService.extractEntitiesInText(text);
        } catch (Exception e) {
            log.warn("本地药品词表抽取异常: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 将药品字段格式化为结构化文本，供大模型上下文与工具返回值使用。
     *
     * @param lib 药品记录
     * @return 【商品名称】【通用名称】【适应症】【用法用量】等标签文本
     */
    public String formatDrugDetail(MedicineLibrary lib) {
        if (lib == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendLine(sb, "商品名称", lib.getTradeName());
        appendLine(sb, "通用名称", lib.getGenericName());
        appendLine(sb, "批准文号", lib.getApprovalNumber());
        appendLine(sb, "生产单位", lib.getManufacturer());
        appendLine(sb, "分类", lib.getCategory());
        appendLine(sb, "适应症", lib.getIndication());
        appendLine(sb, "用法用量", lib.getDosageSummary());
        appendLine(sb, "单次用量", lib.getDoseText());
        if (lib.getDailyFrequency() != null) {
            appendLine(sb, "每日次数", lib.getDailyFrequency() + " 次");
        }
        appendLine(sb, "药品总量", lib.getTotalAmountText());
        appendLine(sb, "用药方式", lib.getUsageMethod());
        appendLine(sb, "餐时", mealTimingLabel(lib.getMealTiming()));
        appendLine(sb, "建议使用时段", lib.getSuggestedSlots());
        appendLine(sb, "注意事项", lib.getWarnings());
        appendLine(sb, "禁忌", lib.getContraindications());
        return sb.toString().trim();
    }

    /**
     * 生成卡片摘要用的核心医学字段文本（不含商品名、批准文号等头部字段）。
     *
     * @param lib 药品记录
     * @return 适应症、用法用量、注意事项、禁忌等拼接文本
     */
    public String formatCardSummary(MedicineLibrary lib) {
        if (lib == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendLine(sb, "适应症", lib.getIndication());
        appendLine(sb, "用法用量", lib.getDosageSummary());
        appendLine(sb, "单次用量", lib.getDoseText());
        if (lib.getDailyFrequency() != null) {
            appendLine(sb, "每日次数", lib.getDailyFrequency() + " 次");
        }
        appendLine(sb, "餐时", mealTimingLabel(lib.getMealTiming()));
        appendLine(sb, "注意事项", lib.getWarnings());
        appendLine(sb, "禁忌", lib.getContraindications());
        return sb.toString().trim();
    }

    /**
     * 在 MySQL 中按商品名或通用名的精确/包含关系回退查询，排除已召回主键并按匹配档位排序。
     * SQL 异常时降级返回空列表，不影响已召回的索引结果。
     *
     * @param kw         已去除首尾空白的关键词
     * @param limit      最大返回条数
     * @param excludeIds 需要排除的药品库主键集合；null 或空集合表示不排除
     * @return 非 null 的回退候选列表
     */
    private List<MedicineLibrary> searchByNameInDb(String kw, int limit, Collection<Long> excludeIds) {
        try {
            LambdaQueryWrapper<MedicineLibrary> wrapper = new LambdaQueryWrapper<>();
            wrapper.and(w -> w.eq(MedicineLibrary::getTradeName, kw)
                    .or().eq(MedicineLibrary::getGenericName, kw)
                    .or().like(MedicineLibrary::getTradeName, kw)
                    .or().like(MedicineLibrary::getGenericName, kw));
            if (excludeIds != null && !excludeIds.isEmpty()) {
                wrapper.notIn(MedicineLibrary::getId, excludeIds);
            }
            wrapper.orderByAsc(MedicineLibrary::getId)
                    // limit 仅拼接经过上限收敛的 int 数值，关键词本身始终走 ? 参数绑定
                    .last("limit " + Math.min(100, limit * 4));
            List<MedicineLibrary> rows = medicineLibraryMapper.selectList(wrapper);
            if (rows == null) {
                return List.of();
            }
            return rows.stream()
                    .sorted(Comparator.comparingInt(row -> matchRank(row, kw)))
                    .limit(limit)
                    .toList();
        } catch (Exception e) {
            log.warn("MySQL 药品名称回退查询失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 计算名称匹配档位，数值越小优先级越高：忽略大小写精确匹配为 0，前缀匹配为 1，其余包含匹配为 2。
     *
     * @param row 药品库记录
     * @param kw  检索关键词
     * @return 匹配档位（0、1 或 2）
     */
    private static int matchRank(MedicineLibrary row, String kw) {
        String trade = row.getTradeName() == null ? "" : row.getTradeName().trim();
        String generic = row.getGenericName() == null ? "" : row.getGenericName().trim();
        if (trade.equalsIgnoreCase(kw) || generic.equalsIgnoreCase(kw)) {
            return 0;
        }
        if (trade.startsWith(kw) || generic.startsWith(kw)) {
            return 1;
        }
        return 2;
    }

    /**
     * 将餐时字典值转换为中文标签；未知值原样返回，null 原样返回以便后续跳过空行。
     *
     * @param mealTiming 餐时编码：{@code before} 饭前、{@code after} 饭后、{@code empty} 空腹、{@code none} 无特殊要求
     * @return 中文餐时说明或原始值；输入为 null 时返回 null
     */
    private static String mealTimingLabel(String mealTiming) {
        if (mealTiming == null) {
            return null;
        }
        return switch (mealTiming.trim()) {
            case "before" -> "饭前";
            case "after" -> "饭后";
            case "empty" -> "空腹";
            case "none" -> "无特殊餐时要求";
            default -> mealTiming;
        };
    }

    /**
     * 向结构化文本追加一行【标签】值；值无有效文本时跳过，行间使用换行符分隔。
     *
     * @param sb    目标文本构建器
     * @param label 字段标签
     * @param value 字段值；null 或空白时忽略
     */
    private static void appendLine(StringBuilder sb, String label, String value) {
        if (!StringUtils.hasText(value)) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append('\n');
        }
        sb.append('【').append(label).append('】').append(value.trim());
    }
}
