package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 家人代管：为对方药箱创建待激活药品及可选提醒草案。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreatePendingRequest {
    @NotBlank(message = ExceptionMessageConstants.OWNER_USER_ID_REQUIRED)
    private String ownerUserId;
    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;
    private Boolean isQuantifiable;
    private String doseText;
    private String totalAmountText;
    private String rule;
    private DraftPlan draftPlan;

    @Data
    public static class DraftPlan {
        private Integer frequency;
        private List<String> times;
        private String doseValue;
        private String doseUnit;
        private String doseText;
        private String repeatMode;
        private List<String> customWeekdays;
        private String mealTiming;
    }
}
