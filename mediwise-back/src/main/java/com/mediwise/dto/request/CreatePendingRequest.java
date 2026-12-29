package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 家人代管：为对方药箱创建待激活药品及可选提醒草案。
 * <p>要求操作人与 {@code ownerUserId} 已建立 {@code accepted} 家庭绑定关系，否则抛业务异常；
 * 创建的待办记录初始状态为 {@code pending}，由对方确认激活（{@code activated}）后才写入正式药箱与提醒。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreatePendingRequest {
    /** 药箱归属人（被代管家人）的用户 ID（users.id）；必填（{@code @NotBlank}），操作人须与其有 accepted 家庭关系 */
    @NotBlank(message = ExceptionMessageConstants.OWNER_USER_ID_REQUIRED)
    private String ownerUserId;

    /** 药品名称；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;

    /** 是否可计量余量；可空，默认 false */
    private Boolean isQuantifiable;

    /** 单次用量描述（如「每次 1 片」）；可空，默认空串 */
    private String doseText;

    /** 总余量描述（如「24粒」）；可空 */
    private String totalAmountText;

    /** 用户侧用药规则备注；可空，默认空串 */
    private String rule;

    /** 可选提醒草案，序列化为 JSON 存入待办记录；可空，对方激活药品且 {@code times} 非空时据此生成提醒 */
    private DraftPlan draftPlan;

    /**
     * 待激活药品的提醒草案：激活待办药品时按 {@code times} 逐时点生成提醒记录。
     * 所有字段均可为 null；仅当 {@code times} 非 null 时才会生成提醒，其余字段按默认值兜底。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    public static class DraftPlan {
        /** 每日服药次数（单位：次/日）；可空，激活生成提醒时默认 1 */
        private Integer frequency;

        /** 计划服药时刻列表（格式 {@code HH:mm}）；为 null 时激活待办不生成任何提醒 */
        private List<String> times;

        /** 单次剂量数值（字符串形式数字，如 "1"）；可空，激活时默认 "1" */
        private String doseValue;

        /** 剂量单位（如「片」「粒」「次」）；可空，激活时默认「次」 */
        private String doseUnit;

        /** 单次剂量展示文案（如「每次 1 片」）；可空，激活时默认空串 */
        private String doseText;

        /** 重复模式：{@code everyday} 每日 / {@code weekday} 工作日（周一至周五）/ {@code custom} 自定义星期；可空，激活时默认 {@code everyday} */
        private String repeatMode;

        /** 自定义星期列表（元素为 "1"~"7" 数字符串，1=周一…7=周日），序列化为 JSON 数组存储；仅 {@code repeatMode=custom} 时生效，可空 */
        private List<String> customWeekdays;

        /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空，激活时默认 {@code none} */
        private String mealTiming;
    }
}
