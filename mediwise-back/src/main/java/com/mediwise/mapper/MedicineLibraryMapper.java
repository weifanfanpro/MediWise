package com.mediwise.mapper;

/**
 * medicine_library 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MedicineLibrary;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MedicineLibraryMapper extends BaseMapper<MedicineLibrary> {
}
