package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.MallOrder;
import org.apache.ibatis.annotations.Mapper;

/**
 * 积分商城订单主表 Mapper，对应表 {@code mall_orders}。
 * <p>注意区分自增内部主键 {@code id} 与对外业务订单号 {@code orderId}（MO 前缀）；订单状态按
 * {@code created → paid → packing → shipping → delivered} 流转，并冗余收货地址快照与状态时间线 JSON。
 * 本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface MallOrderMapper extends BaseMapper<MallOrder> {
}
