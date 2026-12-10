package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 家人绑定关系，对应表 {@code family_relations}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("family_relations")
public class FamilyRelation {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发起方 / 主账号用户 id */
    private String ownerUserId;

    /** 成员用户 id */
    private String memberUserId;

    /** 关系状态：pending / accepted 等 */
    private String status;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}