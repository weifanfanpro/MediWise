package com.mediwise.mapper;

/**
 * mall_products 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallProduct;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MallProductMapper extends BaseMapper<MallProduct> {
}
