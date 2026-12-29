package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MedicineNameIndex;
import org.apache.ibatis.annotations.Mapper;

/**
 * 药品名结构化检索索引 Mapper，对应表 {@code medicine_name_index}。
 * <p>存储商品名、通用名及去剂型变体的归一化名称、n-gram 分词与拼音索引；应用启动时会全量清空重建，
 * 自增主键不具跨次重建稳定性。本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Mapper
public interface MedicineNameIndexMapper extends BaseMapper<MedicineNameIndex> {
}
