package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 服药打卡：指定提醒在某自然日标记为已服。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class TakeMedicineRequest {
    @NotNull(message = ExceptionMessageConstants.REMINDER_ID_REQUIRED)
    private Long reminderId;
    @NotBlank(message = ExceptionMessageConstants.DATE_REQUIRED)
    private String date;
}
