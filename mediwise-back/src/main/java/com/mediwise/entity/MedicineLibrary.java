package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 平台维护的公共药品库，对应表 {@code medicine_library}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("medicine_library")
public class MedicineLibrary {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药品名称 */
    private String name;

    /** 适应症 */
    private String indication;

    /** 用法用量摘要 */
    private String dosageSummary;

    /** 规则提示 */
    private String ruleHint;

    /** 给药途径 */
    private String usageMethod;

    /** 餐次关系 */
    private String mealTiming;

    /** 每日次数 */
    private Integer dailyFrequency;

    /** 注意事项 */
    private String warnings;

    /** 禁忌 */
    private String contraindications;

    /** 生产厂家 */
    private String manufacturer;

    /** 批准文号 */
    private String approvalNumber;

    /** 分类 */
    private String category;

    /** 参考售价 */
    private BigDecimal price;

    /** 库存（展示用） */
    private Integer stock;

    /** 上架状态 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}