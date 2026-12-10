package com.mediwise.mapper;

/**
 * family_relations 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.FamilyRelation;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FamilyRelationMapper extends BaseMapper<FamilyRelation> {
}
