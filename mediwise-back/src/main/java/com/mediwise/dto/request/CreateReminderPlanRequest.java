package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 为药箱条目创建或修改服药提醒计划（时点、剂量、重复规则等）。
 * <p>差量更新：已有时刻原地复用提醒 id，新时刻插入，移除时刻软停用；全程保留历史打卡日志。
 * times 必须非空且为合法 HH:mm，daily_frequency 服务端统一按去重后时刻数写入。
 * 药箱条目不存在或不属于当前用户时抛业务异常；参数校验失败返回业务码 2001。</p>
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

    /** 计划服药时刻列表（元素格式 {@code HH:mm}）；必填且至少 1 个有效时间点，拒绝空列表误清计划 */
    @NotEmpty(message = ExceptionMessageConstants.TIMES_REQUIRED)
    private List<String> times;

    /** 单次剂量数值（字符串形式数字，如 "1"）；可空，默认 "1" */
    private String doseValue;

    /** 剂量单位（如「片」「粒」「次」）；可空，默认「次」 */
    private String doseUnit;

    /** 单次剂量展示文案（如「每次 1 片」）；可空，默认空串 */
    private String doseText;

    /** 重复模式：{@code everyday} 每日 / {@code weekday} 工作日（周一至周五，兼容误传 weekdays 归一）/ {@code custom} 自定义星期（须传 customWeekdays）；可空，默认 {@code everyday} */
    private String repeatMode;

    /** 自定义星期列表（元素为 "1"~"7" 数字符串，1=周一…7=周日），以 JSON 数组字符串存入 custom_weekdays；仅 {@code repeatMode=custom} 时使用，可空 */
    private List<String> customWeekdays;

    /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空，默认 {@code none} */
    private String mealTiming;
}
