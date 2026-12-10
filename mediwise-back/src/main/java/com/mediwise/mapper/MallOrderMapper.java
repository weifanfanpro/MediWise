package com.mediwise.mapper;

/**
 * mall_orders 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MallOrderMapper extends BaseMapper<MallOrder> {
}
