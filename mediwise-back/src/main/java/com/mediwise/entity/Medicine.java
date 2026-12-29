package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.LocalDate;

/**
 * 用户扫药识别或手工补充产生的药品档案，对应表 {@code medicines}；由 {@link UserMedicine} 关联引用。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("medicines")
public class Medicine {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药品商品名称（包装/识别主名称），数据库非空 */
    private String tradeName;

    /** 药品通用名称；未识别到或未填写时为 null */
    private String genericName;

    /** 适应症或功效说明文本；可为 null */
    private String indication;

    /** 用法用量摘要文本；可为 null */
    private String dosageSummary;

    /** 是否可量化并扣减余量：true 表示有明确数量可按单次剂量扣减，false/null 表示不按余量管理 */
    private Boolean isQuantifiable;

    /** 单次用量描述（仅含用量，如“1片”），可为 null */
    private String doseText;

    /** 药品余量描述（如“24粒”），作为加入药箱后的剩余量初始值；未识别时为 null */
    private String totalAmountText;

    /** 给药/用药方式：oral 口服、topical 外用、eye 滴眼、nose 滴鼻、inhalation 吸入、injection 注射、other 其他；可为 null */
    private String usageMethod;

    /** 每日建议服用次数（正整数）；未识别或为 null 时表示未确定 */
    private Integer dailyFrequency;

    /** 餐时关系：none 无特殊要求 / before 饭前 / after 饭后 / empty 空腹；可为 null */
    private String mealTiming;

    /** 建议使用时段（如 morning、noon、evening，多个时段常以英文逗号分隔）；未指定时为 null */
    private String suggestedSlots;

    /** 注意事项文本（模型返回数组时已拼接为文本）；可为 null */
    private String warnings;

    /** 禁忌说明文本（模型返回数组时已拼接为文本）；可为 null */
    private String contraindications;

    /** 生产单位/厂家名称；可为 null */
    private String manufacturer;

    /** 药品批准文号（如国药准字H...），用于推断分类与是否国药；未识别时为 null */
    private String approvalNumber;

    /** 批准文号字母对应的分类：化学药品、中成药、生物制品、进口药品、保健药品、体外诊断试剂、药用辅料等；未识别可为空串/null */
    private String category;

    /** 是否国药准字药品：批准文号含“国药准字”时为 true，未识别到批准文号时通常为 false；历史未推断数据可为 null */
    private Boolean isNationalDrug;

    /** 包装上的生产批号；未识别时为 null */
    private String productionBatch;

    /** 生产日期（LocalDate，格式 yyyy-MM-dd）；未识别或无法解析时为 null */
    private LocalDate productionDate;

    /** 有效期至（LocalDate，格式 yyyy-MM-dd）；包装未直接标注时可由生产日期与明确保质期计算，无法确定时为 null */
    private LocalDate expiryDate;

    /** 最近一次拍照/识别时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；手工档案或未记录时为 null */
    private LocalDateTime lastScanAt;

    /** 档案创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 档案最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
