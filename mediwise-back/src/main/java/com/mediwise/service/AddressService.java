package com.mediwise.service;

import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;

import java.util.List;

/**
 * 用户收货地址维护服务。
 * <p>地址按用户主键 {@code userId} 严格隔离；默认地址（{@code isDefault=true}）在设为默认或新增默认地址时保持全用户唯一，
 * 删除地址为物理删除，不自动递补其他默认地址。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface AddressService {

    /**
     * 查询指定用户的全部收货地址，按是否默认降序、更新时间降序排列。
     *
     * @param userId 当前用户主键（只返回该用户的地址，为空串/不存在时返回空列表）
     * @return 地址列表，无地址时返回空列表而非 null
     */
    List<UserShippingAddress> list(String userId);

    /**
     * 查询指定用户的默认收货地址。
     *
     * @param userId 当前用户主键
     * @return 默认地址；未设置默认地址或已被删除时返回 null
     */
    UserShippingAddress getDefault(String userId);

    /**
     * 新增或更新当前用户的收货地址（{@code addressId} 为空表示新增，非空表示更新）。
     * <p>新增分支若 {@code isDefault} 为 null 默认存 false，新增即为默认时会清除该用户其余默认地址；
     * 更新分支仅覆盖非 null 的 {@code isDefault}，且此时不会联动清除其他默认地址（需用 {@link #setDefault} 保证唯一默认）。</p>
     *
     * @param userId  当前用户主键
     * @param request 地址参数；收货人、电话、省市区、详细地址在 DTO 层要求非空，{@code addressId} 为空新增、非空更新
     * @throws com.mediwise.common.exception.BizException 更新时地址不存在或不属于当前用户（{@code ADDRESS_NOT_FOUND}）时抛出；事务内回滚
     */
    void save(String userId, SaveAddressRequest request);

    /**
     * 将指定地址设为当前用户的默认收货地址，并清除该用户其他地址的默认标记。
     *
     * @param userId    当前用户主键
     * @param addressId 地址业务 ID（非自增主键，须属于当前用户）
     * @throws com.mediwise.common.exception.BizException 地址不存在或不属于当前用户（{@code ADDRESS_NOT_FOUND}）时抛出；事务内回滚
     */
    void setDefault(String userId, String addressId);

    /**
     * 按地址业务 ID 与用户主键联合删除地址（物理删除）。
     *
     * @param userId    当前用户主键
     * @param addressId 地址业务 ID；不存在或不属于当前用户时静默忽略，不抛异常，也不自动重设默认地址
     */
    void delete(String userId, String addressId);
}
