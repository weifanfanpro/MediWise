package com.mediwise.mapper;

/**
 * user_points_logs 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserPointsLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserPointsLogMapper extends BaseMapper<UserPointsLog> {
}
