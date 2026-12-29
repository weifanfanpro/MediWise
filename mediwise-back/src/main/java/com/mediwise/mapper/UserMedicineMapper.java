package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserMedicine;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户药箱条目 Mapper，对应表 {@code user_medicines}。
 * <p>药箱条目通过 {@code medicineId} 关联 {@code medicines} 扫药档案，并通过 {@code ownerUserId} 区分数据归属人、
 * {@code actorUserId} 记录代管操作人。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，
 * 删除为物理删除；查询与删除须由调用方在 Wrapper 中显式校验归属。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface UserMedicineMapper extends BaseMapper<UserMedicine> {
}
