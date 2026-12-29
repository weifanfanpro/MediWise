package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.Medicine;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户扫药药品档案 Mapper，对应表 {@code medicines}。
 * <p>存储扫药识别或手动录入生成的药品档案，供药箱条目通过 {@code medicineId} 引用；区别于公共资料库 {@code medicine_library}。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface MedicineMapper extends BaseMapper<Medicine> {
}
