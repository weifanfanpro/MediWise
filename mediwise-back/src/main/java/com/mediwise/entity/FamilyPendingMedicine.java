package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 家人代添加的待确认药品草稿，对应表 {@code family_pending_medicines}。
 * <p>由归属用户确认后生成药箱条目与提醒（activated），或忽略（ignored），两种处理均为终态。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("family_pending_medicines")
public class FamilyPendingMedicine {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药品及药箱归属用户 id（被代管方、待办收件人），也是确认激活/忽略的权限主体 */
    private String ownerUserId;

    /** 代添加的家人用户 id；正常业务写入必有值，数据库层允许 null */
    private String actorUserId;

    /** 药品名称，激活时原样复制到药箱条目 */
    private String name;

    /** 用药规则摘要，激活时复制到药箱条目；未填写时通常为空串 */
    private String rule;

    /** 是否按剩余量计量并在打卡时扣减：true=是，false/null=否（未指定时默认 false） */
    private Boolean isQuantifiable;

    /** 单次用量描述，如“1片”；未填写时通常为空串 */
    private String doseText;

    /** 初始剩余数量描述，如“24粒”；未填写时可为 null */
    private String totalAmountText;

    /**
     * 提醒计划草稿 JSON 字符串，可包含 frequency、times、doseValue、doseUnit、doseText、repeatMode、
     * customWeekdays、mealTiming 字段；未附带提醒计划时为 null
     */
    private String draftPlan;

    /** 处理状态：pending 待确认 / activated 已激活 / ignored 已忽略，默认 pending */
    private String status;

    /** 确认激活时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；未激活时为 null */
    private LocalDateTime activatedAt;

    /** 忽略时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss）；未忽略时为 null */
    private LocalDateTime ignoredAt;

    /** 执行激活的用户 id（业务上仅 ownerUserId 本人可激活）；未激活或忽略时为 null */
    private String activatedBy;

    /** 激活时生成的 {@code user_medicines.id} 回链；未激活或忽略时为 null */
    private Long userMedicineId;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），状态变更时刷新 */
    private LocalDateTime updatedAt;
}
