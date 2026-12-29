package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分全局配置键值，对应表 {@code points_config}。
 * <p>初始化键含 newUserPoints、takeMedicinePoints、lowStockThresholdDays；当前积分业务主要使用代码常量，Mapper 已预留。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("points_config")
public class PointsConfig {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 配置键（唯一），如 newUserPoints 新用户积分、takeMedicinePoints 单次打卡积分、lowStockThresholdDays 余量预警天数 */
    private String configKey;

    /** 配置值字符串；数值型配置以十进制数字字符串存储，由使用方按 key 解析单位（积分或天）；未配置时可为 null */
    private String configValue;

    /** 配置用途说明；可为 null */
    private String description;

    /** 最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss），无自动更新注解，由写入方维护 */
    private LocalDateTime updatedAt;
}
