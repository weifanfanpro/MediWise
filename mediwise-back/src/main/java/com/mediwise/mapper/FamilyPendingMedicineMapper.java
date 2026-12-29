package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.FamilyPendingMedicine;
import org.apache.ibatis.annotations.Mapper;

/**
 * 家人代管待激活药品草稿 Mapper，对应表 {@code family_pending_medicines}。
 * <p>记录代管操作人 {@code actorUserId}、归属人 {@code ownerUserId}、草稿状态（{@code pending}/{@code activated}/{@code ignored}）
 * 及用药计划 JSON 快照。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface FamilyPendingMedicineMapper extends BaseMapper<FamilyPendingMedicine> {
}
