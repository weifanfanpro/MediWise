package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 根据联网搜索摘要整理出的药品字段建议，用户可选择采用。
 * <p>由 DeepSeek 阅读搜索摘要后生成，尚未写入数据库；除商品名与名称外多数场景字段均可为 null，
 * 采纳前需由用户核对确认。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class MedicineSuggestionVO {
    /** 建议商品名称；AI 未整理出时可与 name 同为 null */
    private String tradeName;

    /** 建议通用名称；可空 */
    private String genericName;

    /** 兼容旧版 App，值与 tradeName 相同 */
    private String name;

    /** 建议适应症 / 功效说明；可空 */
    private String indication;

    /** 建议用法用量摘要；可空 */
    private String dosageSummary;

    /** 建议是否可按总量计量余量；可空 */
    private Boolean isQuantifiable;

    /** 建议单次剂量描述（如「每次 1 片」）；可空 */
    private String doseText;

    /** 建议包装总量描述（如「30片」）；可空 */
    private String totalAmountText;

    /** 建议给药方式：{@code oral} / {@code topical} / {@code eye} / {@code nose} / {@code inhalation} / {@code injection} / {@code other}；可空 */
    private String usageMethod;

    /** 建议每日服药次数，单位：次/日；可空 */
    private Integer dailyFrequency;

    /** 建议餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空 */
    private String mealTiming;

    /** 建议注意事项（AI 返回数组时已拼接为文本）；可空 */
    private String warnings;

    /** 建议禁忌（AI 返回数组时已拼接为文本）；可空 */
    private String contraindications;

    /** 建议服药时段文本；可空 */
    private String suggestedSlots;

    /** 生产厂家 / 生产单位；可空 */
    private String manufacturer;

    /** 建议药品批准文号；可空 */
    private String approvalNumber;

    /** 药品分类中文名，由建议批准文号字母推断（如「化学药品」「中成药」），无法推断时为空串 */
    private String category;

    /** 是否国药，由建议批准文号是否含「国药准字」判定（true=国药，false=非国药） */
    private Boolean isNationalDrug;

    /** 生产批号；可空 */
    private String productionBatch;

    /** 生产日期文本（通常为 {@code yyyy-MM-dd}，由 AI 整理）；可空 */
    private String productionDate;

    /** 有效期至文本（通常为 {@code yyyy-MM-dd}，由 AI 整理）；可空 */
    private String expiryDate;
}
