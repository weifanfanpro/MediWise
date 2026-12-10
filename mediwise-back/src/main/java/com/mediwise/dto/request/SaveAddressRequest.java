package com.mediwise.dto.request;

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
    @NotBlank(message = "收件人不能为空")
    private String receiver;
    @NotBlank(message = "手机号不能为空")
    private String phone;
    @NotBlank(message = "省市区不能为空")
    private String region;
    @NotBlank(message = "详细地址不能为空")
    private String detail;
    private String tag;
    private Boolean isDefault;
}
