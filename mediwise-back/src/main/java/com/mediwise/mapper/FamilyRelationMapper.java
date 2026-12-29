package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.FamilyRelation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 家人绑定关系 Mapper，对应表 {@code family_relations}。
 * <p>唯一键为 {@code (owner_user_id, member_user_id)}；状态为 {@code accepted} 时双向授予家人代管访问权限，解绑为物理删除。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface FamilyRelationMapper extends BaseMapper<FamilyRelation> {
}
