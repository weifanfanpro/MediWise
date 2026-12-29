package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserPointsLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户积分流水 Mapper，对应表 {@code user_points_logs}。
 * <p>记录每次积分变动（{@code earn} 增加 / {@code spend} 扣减）、正负变动值 {@code delta}、业务来源 {@code source} 与关联标识 {@code refId}。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；流水通常只增不删，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface UserPointsLogMapper extends BaseMapper<UserPointsLog> {
}
