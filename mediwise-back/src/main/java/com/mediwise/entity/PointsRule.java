package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分规则配置项，对应表 {@code points_rules}（预留配置表，当前积分服务未读取本表）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("points_rules")
public class PointsRule {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则键（唯一），初始化包含 takeMedicine 服药打卡、newUser 新人注册 */
    private String ruleKey;

    /** 规则展示名称，如“服药打卡”“新人注册”；可为 null */
    private String ruleName;

    /** 规则积分值（单位：积分），默认 0；与流水的正负方向配合解释 */
    private Integer pointsValue;

    /** 规则说明文案；可为 null */
    private String description;

    /** 是否启用该规则：true/false（数据库 1/0），默认 true；null 时按未启用或数据库默认语义处理 */
    private Boolean enabled;

    /** 创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
