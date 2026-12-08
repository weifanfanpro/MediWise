package com.mediwise.service;

import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;

import java.util.List;

public interface AddressService {
    List<UserShippingAddress> list(String userId);
    UserShippingAddress getDefault(String userId);
    void save(String userId, SaveAddressRequest request);
    void setDefault(String userId, String addressId);
    void delete(String userId, String addressId);
}
