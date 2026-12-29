package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MedicineLibrary;
import org.apache.ibatis.annotations.Mapper;

/**
 * 公共药品资料库 Mapper，对应表 {@code medicine_library}。
 * <p>存储平台公共药品资料及知识库入驻状态（{@code status}：{@code in_kb}/{@code not_in_kb}）。
 * 本接口未声明自定义 SQL 方法，CRUD 与分页查询由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface MedicineLibraryMapper extends BaseMapper<MedicineLibrary> {
}
