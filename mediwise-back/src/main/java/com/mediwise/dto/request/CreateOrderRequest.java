package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 积分商城下单请求：收货地址与商品明细。
 * <p>Bean Validation 校验失败返回业务码 2001；地址不属于本人、商品未上架、库存不足或积分不足时抛出业务异常（业务码 3001）。
 * 下单成功后扣减积分并生成初始状态为 {@code created} 的订单。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreateOrderRequest {
    /** 收货地址业务 ID（user_shipping_addresses.address_id）；必填（{@code @NotBlank}），须为当前用户名下地址 */
    @NotBlank(message = ExceptionMessageConstants.ADDRESS_ID_REQUIRED)
    private String addressId;

    /** 兑换商品明细列表；必填且至少 1 项（{@code @NotEmpty}，不可为 null 或空列表） */
    @NotEmpty(message = ExceptionMessageConstants.PRODUCT_LIST_REQUIRED)
    private List<OrderItem> items;

    /**
     * 订单商品明细项：指定兑换商品及购买数量。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    public static class OrderItem {
        /** 商品业务 ID（mall_products.product_id）；必填（{@code @NotBlank}），商品须存在且状态为上架（status=on） */
        @NotBlank(message = ExceptionMessageConstants.PRODUCT_ID_REQUIRED)
        private String productId;

        /** 购买数量（单位：件）；必填（{@code @NotNull}），服务端校验不超过当前库存（正数约束由调用方保证） */
        @NotNull(message = ExceptionMessageConstants.QUANTITY_REQUIRED)
        private Integer quantity;
    }
}
