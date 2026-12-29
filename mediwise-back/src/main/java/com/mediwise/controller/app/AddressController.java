package com.mediwise.controller.app;

import com.mediwise.common.result.R;
import com.mediwise.common.util.CurrentUser;
import com.mediwise.dto.request.SaveAddressRequest;
import com.mediwise.entity.UserShippingAddress;
import com.mediwise.service.AddressService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * App 收货地址，前缀 {@code /api/app/address}。
 * <p>需登录态（{@code Authorization: Bearer <token>}），所有操作仅限当前登录用户本人的地址数据。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/app/address")
@RequiredArgsConstructor
public class AddressController {

    /** 用户收货地址维护服务 */
    private final AddressService addressService;

    /**
     * 查询当前用户的收货地址列表。
     *
     * @param request 当前 HTTP 请求，用于从鉴权上下文提取用户主键
     * @return 当前用户的地址列表
     */
    @GetMapping("/list")
    public R<List<UserShippingAddress>> list(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(addressService.list(userId));
    }

    /**
     * 查询当前用户的默认收货地址。
     *
     * @param request 当前 HTTP 请求
     * @return 默认地址；尚未设置默认地址时 {@code data} 为 null
     */
    @GetMapping("/default")
    public R<UserShippingAddress> getDefault(HttpServletRequest request) {
        String userId = CurrentUser.id(request);
        return R.ok(addressService.getDefault(userId));
    }

    /**
     * 新增或更新收货地址（按请求是否携带地址 ID 区分）。
     *
     * @param request         当前 HTTP 请求
     * @param addressRequest  地址参数（经 {@code @Valid} 校验；设为默认时由 Service 维护唯一默认地址）
     * @return 空成功响应
     */
    @PostMapping
    public R<Void> save(HttpServletRequest request, @Valid @RequestBody SaveAddressRequest addressRequest) {
        String userId = CurrentUser.id(request);
        addressService.save(userId, addressRequest);
        return R.ok();
    }

    /**
     * 将指定地址设为当前用户的默认收货地址（同时取消原默认标记）。
     *
     * @param request   当前 HTTP 请求
     * @param addressId 路径参数：地址 ID
     * @return 空成功响应
     */
    @PutMapping("/{addressId}/default")
    public R<Void> setDefault(HttpServletRequest request, @PathVariable String addressId) {
        String userId = CurrentUser.id(request);
        addressService.setDefault(userId, addressId);
        return R.ok();
    }

    /**
     * 删除当前用户名下的指定收货地址。
     *
     * @param request   当前 HTTP 请求
     * @param addressId 路径参数：地址 ID（仅限本人地址）
     * @return 空成功响应
     */
    @DeleteMapping("/{addressId}")
    public R<Void> delete(HttpServletRequest request, @PathVariable String addressId) {
        String userId = CurrentUser.id(request);
        addressService.delete(userId, addressId);
        return R.ok();
    }
}
