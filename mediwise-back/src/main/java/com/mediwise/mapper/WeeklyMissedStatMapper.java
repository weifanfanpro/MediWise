package com.mediwise.mapper;

/**
 * weekly_missed_stats 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.WeeklyMissedStat;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WeeklyMissedStatMapper extends BaseMapper<WeeklyMissedStat> {
}
