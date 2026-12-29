package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallProduct;
import org.apache.ibatis.annotations.Mapper;

/**
 * 积分商城商品 Mapper，对应表 {@code mall_products}。
 * <p>注意区分自增内部主键 {@code id} 与对外业务商品编号 {@code productId}；上架状态 {@code status} 为 {@code on}/{@code off}。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface MallProductMapper extends BaseMapper<MallProduct> {
}
