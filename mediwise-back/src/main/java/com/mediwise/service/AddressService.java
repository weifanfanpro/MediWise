package com.mediwise.service;

import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;

import java.util.List;

/**
 * 用户收货地址维护。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AddressService {

    /**
     * 地址列表。
     *
     * @param userId 当前用户
     * @return 地址列表
     */
    List<UserShippingAddress> list(String userId);

    /**
     * 默认收货地址。
     *
     * @param userId 当前用户
     * @return 默认地址，可能为 null
     */
    UserShippingAddress getDefault(String userId);

    /**
     * 新增或更新地址。
     *
     * @param userId  当前用户
     * @param request 地址参数
     */
    void save(String userId, SaveAddressRequest request);

    /**
     * 设为默认地址。
     *
     * @param userId    当前用户
     * @param addressId 地址 id
     */
    void setDefault(String userId, String addressId);

    /**
     * 删除地址。
     *
     * @param userId    当前用户
     * @param addressId 地址 id
     */
    void delete(String userId, String addressId);
}