package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户药箱条目，可关联 {@link Medicine} 档案，对应表 {@code user_medicines}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_medicines")
public class UserMedicine {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 药箱归属用户 */
    private String ownerUserId;

    /** 添加 / 操作人 */
    private String actorUserId;

    /** 关联 medicines 档案 id，可空 */
    private Long medicineId;

    /** 药品名称（展示） */
    private String name;

    /** 用药规则摘要 */
    private String rule;

    /** 是否可按总量扣减 */
    private Boolean isQuantifiable;

    /** 单次剂量描述 */
    private String doseText;

    /** 当前总量描述 */
    private String totalAmountText;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}