package com.mediwise.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserShippingAddress;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户收货地址 Mapper，对应表 {@code user_shipping_addresses}。
 * <p>本接口未声明自定义 SQL 方法，CRUD 由 MyBatis-Plus {@link BaseMapper} 提供，删除为物理删除；
 * 地址归属以业务字段 {@code userId} 隔离，调用方查询、更新或删除时须在 Wrapper 中同时限定 {@code addressId} 与 {@code userId}。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Mapper
public interface UserShippingAddressMapper extends BaseMapper<UserShippingAddress> {
}
