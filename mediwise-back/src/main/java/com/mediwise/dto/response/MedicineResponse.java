package com.mediwise.dto.response;

import lombok.Data;

import java.time.LocalDateTime;
import java.time.LocalDate;

/**
 * 药品档案 API 出参，字段与 {@link com.mediwise.entity.Medicine} 一致，供 App 序列化。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class MedicineResponse {

    /** 主键 */
    private Long id;

    /** 药品商品名称 */
    private String tradeName;

    /** 药品通用名称 */
    private String genericName;

    /** 兼容旧版 App，值与 tradeName 相同 */
    private String name;

    /** 适应症 / 功效说明 */
    private String indication;

    /** 用法用量摘要 */
    private String dosageSummary;

    /** 是否可按总量扣减余量 */
    private Boolean isQuantifiable;

    /** 单次剂量描述（展示用） */
    private String doseText;

    /** 总量描述（如 30 片） */
    private String totalAmountText;

    /** 给药途径 / 用法 */
    private String usageMethod;

    /** 每日服药次数 */
    private Integer dailyFrequency;

    /** 餐次关系：餐前 / 餐后 / 无 */
    private String mealTiming;

    /** 建议服药时段（JSON 或文本） */
    private String suggestedSlots;

    /** 注意事项 */
    private String warnings;

    /** 禁忌 */
    private String contraindications;

    private String manufacturer;
    private String approvalNumber;
    private String category;
    private Boolean isNationalDrug;
    private String productionBatch;
    private LocalDate productionDate;
    private LocalDate expiryDate;

    /** 最近一次扫药识别时间 */
    private LocalDateTime lastScanAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
