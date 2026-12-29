package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.WeeklyMissedStat;
import org.apache.ibatis.annotations.Mapper;

/**
 * 周漏服/依从统计 Mapper，对应表 {@code weekly_missed_stats}。
 * <p>存储定时任务预计算的周维度服药统计，业务主键非自增（{@code IdType.INPUT}）。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除；
 * 按用户查询须显式限定 {@code ownerUserId}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface WeeklyMissedStatMapper extends BaseMapper<WeeklyMissedStat> {
}
