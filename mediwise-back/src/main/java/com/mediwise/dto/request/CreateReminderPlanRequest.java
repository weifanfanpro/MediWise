package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 为药箱条目创建服药提醒计划（频次、时点、重复规则等）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreateReminderPlanRequest {
    @NotNull(message = ExceptionMessageConstants.USER_MEDICINE_ID_REQUIRED)
    private Long userMedicineId;
    @NotNull(message = ExceptionMessageConstants.FREQUENCY_REQUIRED)
    private Integer frequency;
    @NotNull(message = ExceptionMessageConstants.TIMES_REQUIRED)
    private List<String> times;
    private String doseValue;
    private String doseUnit;
    private String doseText;
    private String repeatMode;
    private List<String> customWeekdays;
    private String mealTiming;
}
