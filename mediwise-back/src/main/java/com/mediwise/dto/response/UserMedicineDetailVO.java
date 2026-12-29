package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 药箱详情：user_medicines + medicines 药档聚合，供 App 详情页展示与编辑。
 * <p>药箱条目本身保存余量、用量与规则，药档保存适应症等详细资料；聚合时药档字段优先，空则回落药箱字段。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class UserMedicineDetailVO {
    /** 药箱条目 ID（user_medicines.id） */
    private Long id;

    /** 药箱归属人用户 ID（users.id） */
    private String ownerUserId;

    /** 关联 medicines.id 药档 ID；可能为 null（历史未关联药档的数据，编辑保存时会补建） */
    private Long medicineId;

    /** 药品名称（取自药箱条目） */
    private String name;

    /** 用户侧用药规则备注（取自药箱 rule 字段） */
    private String rule;

    /** 是否可按总量扣减余量（取自药箱条目） */
    private Boolean isQuantifiable;

    /** 单次剂量描述（优先取药档 doseText，为空时回落药箱条目值） */
    private String doseText;

    /** 当前总余量描述（如「24粒」，优先取药档值，为空时回落药箱条目值）；未设置余量时为 null */
    private String totalAmountText;

    /** 药箱条目添加时间 */
    private LocalDateTime createdAt;

    // ---------- medicines 药档字段 ----------
    /** 适应症 / 功效说明（取自药档，药档缺失时可能为 null） */
    private String indication;

    /** 用法用量摘要（优先取药档 dosageSummary，为空时回落药箱 rule） */
    private String dosageSummary;

    /** 给药方式：{@code oral} / {@code topical} / {@code eye} / {@code nose} / {@code inhalation} / {@code injection} / {@code other}（取自药档）；可空 */
    private String usageMethod;

    /** 每日服药次数，单位：次/日（取自药档）；可空 */
    private Integer dailyFrequency;

    /** 餐时关系：{@code none} 无要求 / {@code before} 餐前 / {@code after} 餐后 / {@code empty} 空腹（取自药档）；可空 */
    private String mealTiming;

    /** 建议服药时段文本（取自药档）；可空 */
    private String suggestedSlots;

    /** 注意事项（取自药档）；可空 */
    private String warnings;

    /** 禁忌（取自药档）；可空 */
    private String contraindications;
}