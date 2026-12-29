package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 新增或更新收货地址请求（含默认地址标记）。
 * <p>{@code addressId} 为空时新增，非空时更新本人已有地址（地址不存在或不属于本人抛业务异常）。
 * 设为默认地址时会同时清除该用户其它地址的默认标记；字段校验失败返回业务码 2001。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class SaveAddressRequest {
    /** 业务地址 ID（user_shipping_addresses.address_id）；为 null 表示新增（服务端自动生成），非 null 表示更新指定地址 */
    private String addressId;

    /** 收件人姓名；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.RECEIVER_REQUIRED)
    private String receiver;

    /** 联系电话（手机号或座机号，服务端未配置格式正则）；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.PHONE_REQUIRED)
    private String phone;

    /** 省市区行政区划文本（如「浙江省 杭州市 西湖区」）；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.REGION_REQUIRED)
    private String region;

    /** 详细门牌地址；必填（{@code @NotBlank}） */
    @NotBlank(message = ExceptionMessageConstants.DETAIL_ADDRESS_REQUIRED)
    private String detail;

    /** 地址标签（如「家」「公司」）；可空 */
    private String tag;

    /** 是否默认地址；新增时 null 默认 false，更新时 null 保持原值；传 true 时清除其它地址的默认标记 */
    private Boolean isDefault;
}
