package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 药箱详情：user_medicines + medicines 药档聚合，供 App 详情页展示与编辑。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class UserMedicineDetailVO {
    /** 药箱条目 ID（user_medicines.id） */
    private Long id;
    private String ownerUserId;
    /** 关联 medicines.id，可能为空（历史数据） */
    private Long medicineId;
    private String name;
    /** 用户侧用药规则备注 */
    private String rule;
    private Boolean isQuantifiable;
    private String doseText;
    private String totalAmountText;
    private LocalDateTime createdAt;

    // ---------- medicines 药档字段 ----------
    private String indication;
    private String dosageSummary;
    private String usageMethod;
    private Integer dailyFrequency;
    private String mealTiming;
    private String suggestedSlots;
    private String warnings;
    private String contraindications;
}