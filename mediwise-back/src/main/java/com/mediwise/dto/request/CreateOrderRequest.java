package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 积分商城下单：收货地址与商品明细。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class CreateOrderRequest {
    @NotBlank(message = ExceptionMessageConstants.ADDRESS_ID_REQUIRED)
    private String addressId;
    @NotEmpty(message = ExceptionMessageConstants.PRODUCT_LIST_REQUIRED)
    private List<OrderItem> items;

    @Data
    public static class OrderItem {
        @NotBlank(message = ExceptionMessageConstants.PRODUCT_ID_REQUIRED)
        private String productId;
        @NotNull(message = ExceptionMessageConstants.QUANTITY_REQUIRED)
        private Integer quantity;
    }
}
