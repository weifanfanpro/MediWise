package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 服药打卡请求：指定提醒在当前自然日标记为已服。
 * <p>仅允许当天（东八区 {@code yyyy-MM-dd}）打卡，非当天或不在计划时刻前后允许窗口内打卡会抛业务异常（业务码 3001）。
 * 同一天同一提醒重复打卡幂等返回（积分变动为 0）；首次打卡发放积分，并在药品可计量时扣减药箱余量。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class TakeMedicineRequest {
    /** 提醒记录 ID（reminders.id）；必填（{@code @NotNull}），须属于当前登录用户药箱 */
    @NotNull(message = ExceptionMessageConstants.REMINDER_ID_REQUIRED)
    private Long reminderId;

    /** 打卡归属日期，格式 {@code yyyy-MM-dd}；必填（{@code @NotBlank}），且必须等于服务端当天日期（东八区） */
    @NotBlank(message = ExceptionMessageConstants.DATE_REQUIRED)
    private String date;
}
