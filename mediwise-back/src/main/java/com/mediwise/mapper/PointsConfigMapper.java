package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.PointsConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 积分全局配置键值 Mapper，对应表 {@code points_config}（预留配置表，当前积分业务主要使用代码常量）。
 * <p>以 {@code configKey} 存储新人积分、单次打卡积分等配置字符串。本接口未声明自定义 SQL 方法，
 * CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface PointsConfigMapper extends BaseMapper<PointsConfig> {
}
