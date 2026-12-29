package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 更新药箱条目及关联 medicines 药档请求。
 * <p>名称必填，其余可选字段传空串表示清空（服务端 {@code blankToNull} 处理）；同步更新或补建关联药档。
 * 名称校验失败返回业务码 2001，条目不存在或越权时抛业务异常。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class UpdateUserMedicineRequest {
    /** 药品名称（写入药箱 name 与药档 trade_name）；必填（{@code @NotBlank}），入库前 trim */
    @NotBlank(message = ExceptionMessageConstants.MEDICINE_NAME_REQUIRED)
    private String name;

    /** 适应症 / 功效说明；空串或纯空白转为 null */
    private String indication;

    /** 用法用量摘要；为空时作为 {@code rule} 的兜底来源 */
    private String dosageSummary;

    /** 是否可按总量扣减余量；null 按 false 处理；为 false 时药箱余量 {@code totalAmountText} 会被置为 null */
    private Boolean isQuantifiable;

    /** 单次剂量描述（如「每次 1 片」）；可空，药箱侧空白转空串 */
    private String doseText;

    /** 当前总余量描述（如「24粒」）；仅 {@code isQuantifiable=true} 时保留，否则置 null */
    private String totalAmountText;

    /** 给药方式：{@code oral} / {@code topical} / {@code eye} / {@code nose} / {@code inhalation} / {@code injection} / {@code other}；空串转 null */
    private String usageMethod;

    /** 每日服药次数，单位：次/日；可空 */
    private Integer dailyFrequency;

    /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹；空串转 null */
    private String mealTiming;

    /** 建议服药时段文本（如 {@code 08:00,12:00,20:00}）；空串转 null */
    private String suggestedSlots;

    /** 注意事项；空串转 null */
    private String warnings;

    /** 禁忌；空串转 null */
    private String contraindications;

    /** 用户侧用药规则备注；为空时依次回落到 dosageSummary、默认提示文案 */
    private String rule;
}
