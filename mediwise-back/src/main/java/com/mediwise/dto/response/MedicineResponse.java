package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;
import java.time.LocalDate;

/**
 * 药品档案 API 出参，字段与 {@link com.mediwise.entity.Medicine} 一致，供 App 序列化。
 * <p>对应 medicines 表记录，不含用户药箱余量状态；日期为 {@code yyyy-MM-dd}，日期时间为 ISO LocalDateTime 格式。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class MedicineResponse {

    /** 药档主键（medicines.id） */
    private Long id;

    /** 药品商品名称 */
    private String tradeName;

    /** 药品通用名称；未识别出时可为 null */
    private String genericName;

    /** 兼容旧版 App 的药品名称，值与 tradeName 相同 */
    private String name;

    /** 适应症 / 功效说明；可空 */
    private String indication;

    /** 用法用量摘要；可空 */
    private String dosageSummary;

    /** 是否可按总量扣减余量；可空 */
    private Boolean isQuantifiable;

    /** 单次剂量描述（展示用，如「每次 1 片」）；可空 */
    private String doseText;

    /** 包装总量描述（如「30片」），非实时余量；可空 */
    private String totalAmountText;

    /** 给药途径 / 用法：{@code oral} 口服 / {@code topical} 外用 / {@code eye} 滴眼 / {@code nose} 滴鼻 / {@code inhalation} 吸入 / {@code injection} 注射 / {@code other} 其他；可空 */
    private String usageMethod;

    /** 每日服药次数，单位：次/日；可空 */
    private Integer dailyFrequency;

    /** 餐次关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空 */
    private String mealTiming;

    /** 建议服药时段文本（如 {@code 08:00,12:00,20:00}）；可空 */
    private String suggestedSlots;

    /** 注意事项；可空 */
    private String warnings;

    /** 禁忌；可空 */
    private String contraindications;

    /** 生产厂家 / 生产单位；可空 */
    private String manufacturer;

    /** 药品批准文号（如「国药准字Hxxxxxxxx」）；可空 */
    private String approvalNumber;

    /** 药品分类中文名，由批准文号字母推断：H 化学药品、Z 中成药、S 生物制品、J 进口药品、B 保健药品、T 体外诊断试剂、F 药用辅料；无法识别时为空串 */
    private String category;

    /** 是否国药（批准文号含「国药准字」为 true）；可空 */
    private Boolean isNationalDrug;

    /** 生产批号；可空 */
    private String productionBatch;

    /** 生产日期（格式 {@code yyyy-MM-dd}）；可空 */
    private LocalDate productionDate;

    /** 有效期至（格式 {@code yyyy-MM-dd}；包装未直接标注时由生产日期与保质期计算）；可空 */
    private LocalDate expiryDate;

    /** 最近一次扫药识别时间；未经过扫药识别时为 null */
    private LocalDateTime lastScanAt;

    /** 档案创建时间 */
    private LocalDateTime createdAt;

    /** 档案最后更新时间 */
    private LocalDateTime updatedAt;
}
