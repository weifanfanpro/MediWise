package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 更新药箱条目及关联 medicines 药档。
 * 名称必填，其余字段传空串表示清空（可选字段）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class UpdateUserMedicineRequest {
    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;
    private String indication;
    private String dosageSummary;
    private Boolean isQuantifiable;
    private String doseText;
    private String totalAmountText;
    private String usageMethod;
    private Integer dailyFrequency;
    private String mealTiming;
    private String suggestedSlots;
    private String warnings;
    private String contraindications;
    private String rule;
}
