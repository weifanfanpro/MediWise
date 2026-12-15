package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 根据联网搜索摘要整理出的药品字段建议，用户可选择采用。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class MedicineSuggestionVO {
    private String tradeName;
    private String genericName;
    /** 兼容旧版 App，值与 tradeName 相同 */
    private String name;
    private String indication;
    private String dosageSummary;
    private Boolean isQuantifiable;
    private String doseText;
    private String totalAmountText;
    private String usageMethod;
    private Integer dailyFrequency;
    private String mealTiming;
    private String warnings;
    private String contraindications;
    private String suggestedSlots;
    private String manufacturer;
    private String approvalNumber;
    private String category;
    private Boolean isNationalDrug;
    private String productionBatch;
    private String productionDate;
    private String expiryDate;
}
