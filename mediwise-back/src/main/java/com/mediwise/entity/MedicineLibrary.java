package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台维护的公共药品库，对应表 {@code medicine_library}。
 * <p>{@code status} 表示是否已写入依尼知识库：{@code in_kb} / {@code not_in_kb}。</p>
 *
 * @author mediwise
 * @date 2026/12/11
 */
@Data
@TableName("medicine_library")
public class MedicineLibrary {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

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

    /** 药品总量描述 */
    private String totalAmountText;

    /** 用药方式：oral/topical/eye 等 */
    private String usageMethod;

    /** 能否量化余量 */
    private Boolean isQuantifiable;

    /** 餐时：none/before/after/empty */
    private String mealTiming;

    /** 建议使用时段 */
    private String suggestedSlots;

    /** 注意事项 */
    private String warnings;

    /** 禁忌 */
    private String contraindications;

    /** 分类（批准文号字母对应类别） */
    private String category;

    /** 是否国药（国药准字） */
    private Boolean isNationalDrug;

    /** 药品图片 URL（MinIO 公开访问地址） */
    private String imageUrl;

    /**
     * 历史向量库同步标记：{@code in_kb} / {@code not_in_kb}。
     * 药品咨询已改为纯直读本表，不再依赖该字段；保留仅为数据库结构兼容，不作上下架开关。
     */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
