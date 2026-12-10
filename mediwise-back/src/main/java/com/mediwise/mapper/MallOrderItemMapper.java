package com.mediwise.mapper;

/**
 * mall_order_items 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallOrderItem;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MallOrderItemMapper extends BaseMapper<MallOrderItem> {
}
