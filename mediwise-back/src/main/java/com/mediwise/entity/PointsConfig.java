package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分全局配置键值，对应表 {@code points_config}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("points_config")
public class PointsConfig {

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 配置键 */
    private String configKey;

    /** 配置值 */
    private String configValue;

    /** 说明 */
    private String description;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}