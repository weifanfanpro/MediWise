package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.LocalDate;

/**
 * 用户扫药 / 手填产生的药品档案，对应表 {@code medicines}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("medicines")
public class Medicine {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药品商品名称 */
    private String tradeName;

    /** 药品通用名称 */
    private String genericName;

    /** 适应症 / 功效 */
    private String indication;

    /** 用法用量摘要 */
    private String dosageSummary;

    /** 是否可按总量扣减余量 */
    private Boolean isQuantifiable;

    /** 单次剂量描述 */
    private String doseText;

    /** 包装总量描述（如 30 片） */
    private String totalAmountText;

    /** 给药途径 / 用法 */
    private String usageMethod;

    /** 每日服药次数 */
    private Integer dailyFrequency;

    /** 餐次关系 */
    private String mealTiming;

    /** 建议服药时段 */
    private String suggestedSlots;

    /** 注意事项 */
    private String warnings;

    /** 禁忌 */
    private String contraindications;

    /** 生产单位 */
    private String manufacturer;

    /** 批准文号 */
    private String approvalNumber;

    /** 分类（由批准文号字母推断） */
    private String category;

    /** 是否国药（由批准文号推断） */
    private Boolean isNationalDrug;

    /** 生产批号 */
    private String productionBatch;

    /** 生产日期 */
    private LocalDate productionDate;

    /** 有效期至；包装未直接标注时由生产日期与保质期计算 */
    private LocalDate expiryDate;

    /** 最近一次扫药识别时间 */
    private LocalDateTime lastScanAt;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
