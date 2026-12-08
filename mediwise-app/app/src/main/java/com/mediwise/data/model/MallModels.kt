package com.mediwise.data.model

import com.google.gson.annotations.SerializedName

/** 商城商品，对应后端 MallProduct。 */
data class MallProduct(
    @SerializedName("id") val id: Long = 0,
    @SerializedName("productId") val productId: String = "",
    @SerializedName("name") val name: String = "",
    @SerializedName("description") val description: String? = null,
    @SerializedName("coverUrl") val coverUrl: String? = null,
    @SerializedName("pointsPrice") val pointsPrice: Int = 0,
    @SerializedName("cashPrice") val cashPrice: Double? = null,
    @SerializedName("originalPrice") val originalPrice: Double? = null,
    @SerializedName("stock") val stock: Int = 0,
    @SerializedName("salesCount") val salesCount: Int = 0,
    @SerializedName("rating") val rating: Double? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("status") val status: String? = null
)

/** 收货地址，对应后端 UserShippingAddress。 */
data class ShippingAddress(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("addressId") val addressId: String,
    @SerializedName("receiver") val receiver: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("region") val region: String? = null,
    @SerializedName("detail") val detail: String? = null,
    @SerializedName("tag") val tag: String? = null,
    @SerializedName("isDefault") val isDefault: Boolean? = null
) {
    /** 完整地址文本 */
    val fullAddress: String
        get() = listOfNotNull(region, detail).joinToString(" ").ifEmpty { "未填写地址" }
}

/** 保存地址请求。 */
data class SaveAddressRequest(
    @SerializedName("addressId") val addressId: String? = null,
    @SerializedName("receiver") val receiver: String,
    @SerializedName("phone") val phone: String,
    @SerializedName("region") val region: String,
    @SerializedName("detail") val detail: String,
    @SerializedName("tag") val tag: String? = null,
    @SerializedName("isDefault") val isDefault: Boolean = false
)

/** 商城订单，对应后端 MallOrder。 */
data class MallOrder(
    @SerializedName("id") val id: Long = 0,
    @SerializedName("orderId") val orderId: String,
    @SerializedName("status") val status: String? = null,
    @SerializedName("pointsCost") val pointsCost: Int = 0,
    @SerializedName("pointsBalanceAfter") val pointsBalanceAfter: Int? = null,
    @SerializedName("addressSnapshot") val addressSnapshot: String? = null,
    @SerializedName("statusTimeline") val statusTimeline: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null
)

/** 下单请求。 */
data class CreateOrderRequest(
    @SerializedName("addressId") val addressId: String,
    @SerializedName("items") val items: List<OrderItem>
) {
    data class OrderItem(
        @SerializedName("productId") val productId: String,
        @SerializedName("quantity") val quantity: Int
    )
}

/** 订单状态的中文展示。 */
fun orderStatusLabel(status: String?): String = when (status) {
    "created" -> "待支付"
    "paid" -> "已支付"
    "packing" -> "打包中"
    "shipping" -> "配送中"
    "delivered" -> "已送达"
    else -> "未知状态"
}
