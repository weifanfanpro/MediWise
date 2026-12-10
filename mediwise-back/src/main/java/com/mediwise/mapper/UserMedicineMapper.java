package com.mediwise.mapper;

/**
 * user_medicines 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserMedicine;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMedicineMapper extends BaseMapper<UserMedicine> {
}
