package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 加入药箱 / 手动录入药品请求。
 * <p>
 * 除 {@code name} 外均可选；手动录入时应尽量覆盖 medicines 表业务字段，
 * 便于后续提醒、详情展示与药品库同步。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AddMedicineRequest {
    /** 已有 medicines 记录 ID（扫药 / 药品库场景）；为空则按下方字段新建 */
    private Long medicineId;

    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;

    /** 适应症 */
    private String indication;
    /** 用法用量摘要 */
    private String dosageSummary;
    /** 是否可计量余量 */
    private Boolean isQuantifiable;
    /** 单次用量描述，如「每次 1 粒」 */
    private String doseText;
    /** 总余量描述，如「24粒」 */
    private String totalAmountText;
    /** 给药方式：oral / topical / eye / nose / inhalation / injection / other */
    private String usageMethod;
    /** 每日次数 */
    private Integer dailyFrequency;
    /** 餐时：none / before / after / empty */
    private String mealTiming;
    /** 建议时段，如 08:00,12:00,20:00 */
    private String suggestedSlots;
    /** 注意事项 */
    private String warnings;
    /** 禁忌 */
    private String contraindications;
    /** 用户侧用药规则备注（写入 user_medicines.rule） */
    private String rule;
    /** 可选家人用户 id：绑定后直接把药品加入对方药箱，为空则加入本人药箱 */
    private String targetUserId;
}
