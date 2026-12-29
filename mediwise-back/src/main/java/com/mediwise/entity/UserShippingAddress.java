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

    /** 自增主键（内部数据库 id） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务地址 id，全局唯一（生成格式如 AD 加时间戳与随机后缀），对外新增/更新/下单均传此值 */
    private String addressId;

    /** 地址归属用户 id；查询、修改和下单均按该用户隔离权限 */
    private String userId;

    /** 收货人姓名；未填写时可为 null */
    private String receiver;

    /** 收货联系电话（手机号或固话字符串）；未填写时可为 null */
    private String phone;

    /** 省、市、区等行政区划拼接文本（如“浙江省杭州市西湖区”）；可为 null */
    private String region;

    /** 街道、门牌号等详细地址文本；可为 null */
    private String detail;

    /** 地址标签（如家、公司等自由文本，长度上限 20）；未设置时为 null */
    private String tag;

    /** 是否默认收货地址：true 默认 / false 普通，默认 false；设置默认时会清除该用户其他地址的默认标记 */
    private Boolean isDefault;

    /** 地址创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 地址最近修改时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
