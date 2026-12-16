package com.mediwise.agent.dto;

import lombok.Data;

/**
 * 管理端知识入库：字段与药品库 {@code medicine_library} 对齐，便于后续关联。
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Data
public class KnowledgeIngestRequest {

    /** 关联药品库主键；有值时入库成功后将该条 status 标为 in_kb。 */
    private Long libraryId;

    /**
     * 为 true 且未传 libraryId 时：先写入药品库再入库知识库并回填关联。
     * 已传 libraryId 时忽略本字段。
     */
    private Boolean syncToLibrary;

    /** 药品商品名称 */
    private String tradeName;

    /** 药品通用名称 */
    private String genericName;

    /** 批准文号 */
    private String approvalNumber;

    /** 生产单位 */
    private String manufacturer;

    /** 适应症 */
    private String indication;

    /** 用法用量摘要 */
    private String dosageSummary;

    /** 每日次数 */
    private Integer dailyFrequency;

    /** 单次用量描述 */
    private String doseText;

    /** 药品总量 */
    private String totalAmountText;

    /** 用药方式 */
    private String usageMethod;

    /** 能否量化 */
    private Boolean isQuantifiable;

    /** 餐时 */
    private String mealTiming;

    /** 建议使用时段 */
    private String suggestedSlots;

    /** 注意事项 */
    private String warnings;

    /** 禁忌 */
    private String contraindications;

    /** 分类（批准文号字母类别） */
    private String category;

    /** 是否国药 */
    private Boolean isNationalDrug;

    /**
     * 补充正文（可选）。与结构化字段一并切分入库；
     * 若结构化字段已够完整，可留空。
     */
    private String extraContent;

    /** 来源标识，默认 manual */
    private String source;

    /** 业务文档 ID，便于覆盖更新 */
    private String docId;
}
