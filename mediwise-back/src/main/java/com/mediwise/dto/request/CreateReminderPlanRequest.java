package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 为药箱条目创建服药提醒计划（频次、时点、重复规则等）。
 * <p>创建为覆盖式重建：先删除该药箱条目下全部旧提醒及关联打卡日志，再按 {@code times} 逐时点新建提醒（同一 {@code planId}），
 * 并回写药箱条目 {@code rule} 摘要。药箱条目不存在或不属于当前用户时抛业务异常（业务码 3001）；参数校验失败返回业务码 2001。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreateReminderPlanRequest {
    /** 药箱条目 ID（user_medicines.id）；必填（{@code @NotNull}），须属于当前登录用户 */
    @NotNull(message = ExceptionMessageConstants.USER_MEDICINE_ID_REQUIRED)
    private Long userMedicineId;

    /** 每日服药次数（单位：次/日），写入提醒的 daily_frequency 并用于生成规则摘要；必填（{@code @NotNull}） */
    @NotNull(message = ExceptionMessageConstants.FREQUENCY_REQUIRED)
    private Integer frequency;

    /** 计划服药时刻列表（元素格式 {@code HH:mm}）；必填（{@code @NotNull}），空列表会清空旧提醒且不新建提醒 */
    @NotNull(message = ExceptionMessageConstants.TIMES_REQUIRED)
    private List<String> times;

    /** 单次剂量数值（字符串形式数字，如 "1"）；可空，默认 "1" */
    private String doseValue;

    /** 剂量单位（如「片」「粒」「次」）；可空，默认「次」 */
    private String doseUnit;

    /** 单次剂量展示文案（如「每次 1 片」）；可空，默认空串 */
    private String doseText;

    /** 重复模式：{@code everyday} 每日 / {@code weekday} 工作日（周一至周五）/ {@code custom} 自定义星期；可空，默认 {@code everyday} */
    private String repeatMode;

    /** 自定义星期列表（元素为 "1"~"7" 数字符串，1=周一…7=周日），以 JSON 数组字符串存入 custom_weekdays；仅 {@code repeatMode=custom} 时使用，可空 */
    private List<String> customWeekdays;

    /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空，默认 {@code none} */
    private String mealTiming;
}
