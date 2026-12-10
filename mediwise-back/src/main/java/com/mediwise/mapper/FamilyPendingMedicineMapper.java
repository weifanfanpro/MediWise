package com.mediwise.mapper;

/**
 * family_pending_medicines 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.FamilyPendingMedicine;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FamilyPendingMedicineMapper extends BaseMapper<FamilyPendingMedicine> {
}
