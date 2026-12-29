package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.PointsRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 积分规则配置 Mapper，对应表 {@code points_rules}（预留配置表，当前积分服务未读取本表，仍使用代码常量）。
 * <p>本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；主键自增，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface PointsRuleMapper extends BaseMapper<PointsRule> {
}
