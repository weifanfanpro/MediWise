package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 新增或更新收货地址（含默认地址标记）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class SaveAddressRequest {
    private String addressId;
    @NotBlank(message = ExceptionMessageConstants.RECEIVER_REQUIRED)
    private String receiver;
    @NotBlank(message = ExceptionMessageConstants.PHONE_REQUIRED)
    private String phone;
    @NotBlank(message = ExceptionMessageConstants.REGION_REQUIRED)
    private String region;
    @NotBlank(message = ExceptionMessageConstants.DETAIL_ADDRESS_REQUIRED)
    private String detail;
    private String tag;
    private Boolean isDefault;
}
