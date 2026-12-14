package com.mediwise.dto.request;

import lombok.Data;
import java.time.LocalDate;

/**
 * 更新药品档案业务字段（不含 id、时间戳；id 由路径参数写入）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class UpdateMedicineRequest {

    /** 药品商品名称 */
    private String tradeName;

    /** 药品通用名称 */
    private String genericName;

    /** 兼容旧版 App */
    private String name;

    /** 适应症 / 功效说明 */
    private String indication;

    /** 用法用量摘要 */
    private String dosageSummary;

    /** 是否可按总量扣减余量 */
    private Boolean isQuantifiable;

    /** 单次剂量描述 */
    private String doseText;

    /** 总量描述 */
    private String totalAmountText;

    /** 给药途径 / 用法 */
    private String usageMethod;

    /** 每日服药次数 */
    private Integer dailyFrequency;

    /** 餐次关系 */
    private String mealTiming;

    /** 建议服药时段 */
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
}
