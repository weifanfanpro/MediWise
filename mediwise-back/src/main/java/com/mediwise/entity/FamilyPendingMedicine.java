package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 家人代管药箱待激活草稿，对应表 {@code family_pending_medicines}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("family_pending_medicines")
public class FamilyPendingMedicine {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 被代管方用户 id */
    private String ownerUserId;

    /** 代管操作人 */
    private String actorUserId;

    /** 药品名称 */
    private String name;

    /** 用药规则摘要 */
    private String rule;

    /** 是否可量化余量 */
    private Boolean isQuantifiable;

    /** 单次剂量描述 */
    private String doseText;

    /** 总量描述 */
    private String totalAmountText;

    /** 提醒计划草稿 JSON */
    private String draftPlan;

    /** 状态：pending / activated / ignored */
    private String status;

    /** 激活时间 */
    private LocalDateTime activatedAt;

    /** 忽略时间 */
    private LocalDateTime ignoredAt;

    /** 激活操作人 */
    private String activatedBy;

    /** 激活后生成的药箱条目 id */
    private Long userMedicineId;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}