package com.mediwise.mapper;

/**
 * points_config 表数据访问（预留，暂未注入业务）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.PointsConfig;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PointsConfigMapper extends BaseMapper<PointsConfig> {
}
