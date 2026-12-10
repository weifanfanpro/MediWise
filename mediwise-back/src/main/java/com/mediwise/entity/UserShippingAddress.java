package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户收货地址，对应表 {@code user_shipping_addresses}。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("user_shipping_addresses")
public class UserShippingAddress {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务地址 id */
    private String addressId;

    /** 用户 id */
    private String userId;

    /** 收件人 */
    private String receiver;

    /** 联系电话 */
    private String phone;

    /** 省市区 */
    private String region;

    /** 详细地址 */
    private String detail;

    /** 标签（家/公司等） */
    private String tag;

    /** 是否默认地址 */
    private Boolean isDefault;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}