package com.mediwise.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mediwise.common.exception.BizException;
import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;
import com.mediwise.mapper.UserShippingAddressMapper;
import com.mediwise.service.AddressService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * {@inheritDoc}
 * <p>实现：维护默认地址互斥，新增/更新在事务内落库。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AddressServiceImpl implements AddressService {

    private final UserShippingAddressMapper addressMapper;

    @Override
    public List<UserShippingAddress> list(String userId) {
        return addressMapper.selectList(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getUserId, userId)
                        .orderByDesc(UserShippingAddress::getIsDefault)
                        .orderByDesc(UserShippingAddress::getUpdatedAt));
    }

    @Override
    public UserShippingAddress getDefault(String userId) {
        return addressMapper.selectOne(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getUserId, userId)
                        .eq(UserShippingAddress::getIsDefault, true));
    }

    @Override
    @Transactional
    public void save(String userId, SaveAddressRequest request) {
        if (request.getAddressId() != null) {
            UserShippingAddress address = addressMapper.selectOne(
                    new LambdaQueryWrapper<UserShippingAddress>()
                            .eq(UserShippingAddress::getAddressId, request.getAddressId())
                            .eq(UserShippingAddress::getUserId, userId));
            if (address == null) {
                throw new BizException(ADDRESS_NOT_FOUND);
            }
            address.setReceiver(request.getReceiver());
            address.setPhone(request.getPhone());
            address.setRegion(request.getRegion());
            address.setDetail(request.getDetail());
            address.setTag(request.getTag());
            if (request.getIsDefault() != null) {
                address.setIsDefault(request.getIsDefault());
            }
            address.setUpdatedAt(LocalDateTime.now());
            addressMapper.updateById(address);
        } else {
            UserShippingAddress address = new UserShippingAddress();
            address.setAddressId("AD" + System.currentTimeMillis() + String.format("%04d", new java.util.Random().nextInt(10000)));
            address.setUserId(userId);
            address.setReceiver(request.getReceiver());
            address.setPhone(request.getPhone());
            address.setRegion(request.getRegion());
            address.setDetail(request.getDetail());
            address.setTag(request.getTag());
            address.setIsDefault(request.getIsDefault() != null ? request.getIsDefault() : false);
            address.setCreatedAt(LocalDateTime.now());
            address.setUpdatedAt(LocalDateTime.now());
            addressMapper.insert(address);

            if (Boolean.TRUE.equals(address.getIsDefault())) {
                clearOtherDefault(userId, address.getAddressId());
            }
        }
    }

    @Override
    @Transactional
    public void setDefault(String userId, String addressId) {
        UserShippingAddress address = addressMapper.selectOne(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getAddressId, addressId)
                        .eq(UserShippingAddress::getUserId, userId));
        if (address == null) {
            throw new BizException(ADDRESS_NOT_FOUND);
        }
        address.setIsDefault(true);
        address.setUpdatedAt(LocalDateTime.now());
        addressMapper.updateById(address);
        clearOtherDefault(userId, addressId);
    }

    @Override
    public void delete(String userId, String addressId) {
        addressMapper.delete(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getAddressId, addressId)
                        .eq(UserShippingAddress::getUserId, userId));
    }

    private void clearOtherDefault(String userId, String excludeAddressId) {
        List<UserShippingAddress> addresses = list(userId);
        for (UserShippingAddress addr : addresses) {
            if (!addr.getAddressId().equals(excludeAddressId) && Boolean.TRUE.equals(addr.getIsDefault())) {
                addr.setIsDefault(false);
                addr.setUpdatedAt(LocalDateTime.now());
                addressMapper.updateById(addr);
            }
        }
    }
}
