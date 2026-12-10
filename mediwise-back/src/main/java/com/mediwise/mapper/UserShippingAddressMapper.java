package com.mediwise.mapper;

/**
 * user_shipping_addresses 表数据访问。
 *
 * @author mediwise
 * @date 2026/12/10
 */
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mediwise.entity.UserShippingAddress;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserShippingAddressMapper extends BaseMapper<UserShippingAddress> {
}
