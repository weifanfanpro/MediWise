package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallOrderItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 积分商城订单明细 Mapper，对应表 {@code mall_order_items}。
 * <p>按业务订单号 {@code orderId} 关联商城订单主表，保存下单时的商品名称、封面与积分单价快照。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface MallOrderItemMapper extends BaseMapper<MallOrderItem> {
}
