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
 * 用户收货地址服务实现，按用户隔离地址数据并维护默认地址标记。
 * <p>新增、更新与设为默认在事务内落库；新增默认地址或调用设为默认接口时清除同用户其他默认地址。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Service
@RequiredArgsConstructor
public class AddressServiceImpl implements AddressService {

    /** 用户收货地址 Mapper。 */
    private final UserShippingAddressMapper addressMapper;

    /**
     * {@inheritDoc}
     * <p>实现：仅查询当前用户地址，按是否默认降序、更新时间降序排列。</p>
     */
    @Override
    public List<UserShippingAddress> list(String userId) {
        return addressMapper.selectList(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getUserId, userId)
                        .orderByDesc(UserShippingAddress::getIsDefault)
                        .orderByDesc(UserShippingAddress::getUpdatedAt));
    }

    /**
     * {@inheritDoc}
     * <p>实现：查询当前用户 isDefault 为 true 的地址，未设置默认地址时返回 null。</p>
     */
    @Override
    public UserShippingAddress getDefault(String userId) {
        return addressMapper.selectOne(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getUserId, userId)
                        .eq(UserShippingAddress::getIsDefault, true));
    }

    /**
     * 新增或更新当前用户的收货地址。
     * <p>实现：addressId 非空时校验地址归属并更新非空默认标记，不联动清理其他默认地址；
     * addressId 为空时生成新地址 ID 插入，若设为默认则清除该用户其他默认地址。全程在事务内执行。</p>
     *
     * @param userId  当前用户 ID
     * @param request 地址参数，addressId 为空表示新增，非空表示更新
     * @throws BizException addressId 非空但地址不存在或不属于当前用户时抛出
     */
    @Override
    @Transactional
    public void save(String userId, SaveAddressRequest request) {
        if (request.getAddressId() != null) {
            // 更新分支：同时按 addressId 与 userId 匹配，防止越权修改他人地址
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
                // 新增即为默认地址时，清除同用户其余默认地址
                clearOtherDefault(userId, address.getAddressId());
            }
        }
    }

    /**
     * 将指定地址设为当前用户的默认收货地址。
     *
     * @param userId    当前用户 ID
     * @param addressId 地址 ID
     * @throws BizException 地址不存在或不属于当前用户时抛出
     */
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
        // 目标地址置为默认后清除其余默认地址，保证默认地址唯一
        clearOtherDefault(userId, addressId);
    }

    /**
     * {@inheritDoc}
     * <p>实现：按地址 ID 与 userId 联合删除，地址不存在时静默忽略。</p>
     */
    @Override
    public void delete(String userId, String addressId) {
        addressMapper.delete(
                new LambdaQueryWrapper<UserShippingAddress>()
                        .eq(UserShippingAddress::getAddressId, addressId)
                        .eq(UserShippingAddress::getUserId, userId));
    }

    /**
     * 清除指定用户除排除地址外的其他默认地址标记。
     *
     * @param userId           用户 ID
     * @param excludeAddressId 需保留默认标记的地址 ID
     */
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
