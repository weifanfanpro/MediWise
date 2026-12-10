package com.mediwise.dto.request;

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
    @NotNull(message = "reminderId不能为空")
    private Long reminderId;
    @NotBlank(message = "date不能为空")
    private String date;
}
