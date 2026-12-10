package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分规则配置项，对应表 {@code points_rules}（预留，业务暂未注入 Mapper）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("points_rules")
public class PointsRule {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则键 */
    private String ruleKey;

    /** 规则名称 */
    private String ruleName;

    /** 积分值 */
    private Integer pointsValue;

    /** 说明 */
    private String description;

    /** 是否启用 */
    private Boolean enabled;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}