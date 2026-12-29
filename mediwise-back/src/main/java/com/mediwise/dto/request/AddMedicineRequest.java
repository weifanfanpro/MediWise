package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 加入药箱 / 手动录入药品请求。
 * <p>
 * 除 {@code name} 外均可选；手动录入时应尽量覆盖 medicines 表业务字段，
 * 便于后续提醒、详情展示与药品库同步。
 * 带 {@code @NotBlank} 的字段校验失败时由统一异常处理返回业务码 2001（参数错误）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class AddMedicineRequest {
    /** 已有 medicines 药档 ID；非空则直接关联该药档（同药箱同药档去重，已存在直接返回），为 null 则按下方字段新建药档 */
    private Long medicineId;

    /** 药品名称；必填（{@code @NotBlank}），为 null、空串或纯空白时校验失败 */
    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;

    /** 适应症 / 功效说明；可空，仅 {@code medicineId} 为空新建药档时写入药档 */
    private String indication;

    /** 用法用量摘要；可空，新建药档时写入药档，并作为 {@code rule} 为空时的兜底规则 */
    private String dosageSummary;

    /** 是否可计量余量（用于余量扣减与低库存估算）；可空，null 按 false 处理 */
    private Boolean isQuantifiable;

    /** 单次用量描述，如「每次 1 粒」；可空，药箱条目默认空串 */
    private String doseText;

    /** 总余量描述，如「24粒」；可空 */
    private String totalAmountText;

    /** 给药方式：{@code oral} 口服 / {@code topical} 外用 / {@code eye} 滴眼 / {@code nose} 滴鼻 / {@code inhalation} 吸入 / {@code injection} 注射 / {@code other} 其他；可空 */
    private String usageMethod;

    /** 每日服药次数，单位：次/日；可空 */
    private Integer dailyFrequency;

    /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；可空 */
    private String mealTiming;

    /** 建议服药时段文本，如 {@code 08:00,12:00,20:00}；可空 */
    private String suggestedSlots;

    /** 注意事项；可空 */
    private String warnings;

    /** 禁忌；可空 */
    private String contraindications;

    /** 用户侧用药规则备注（写入 user_medicines.rule）；为空时回落到 dosageSummary，再为空则写默认提示文案 */
    private String rule;

    /** 可选家人用户 ID：非空时把药品加入对方药箱（需双方已绑定为 accepted 关系），为 null 则加入本人药箱 */
    private String targetUserId;
}
