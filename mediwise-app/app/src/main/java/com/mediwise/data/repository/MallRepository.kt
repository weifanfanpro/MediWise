package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.CreateOrderRequest
import com.mediwise.data.model.MallOrder
import com.mediwise.data.model.MallProduct
import com.mediwise.data.model.SaveAddressRequest
import com.mediwise.data.model.ShippingAddress
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall

/** 积分商城：商品与订单。 */
class MallRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun products(): List<MallProduct> = apiCall(tokenStore) { api.mallProducts() }

    suspend fun product(productId: String): MallProduct = apiCall(tokenStore) { api.mallProduct(productId) }

    suspend fun orders(): List<MallOrder> = apiCall(tokenStore) { api.mallOrders() }

    suspend fun order(orderId: String): MallOrder = apiCall(tokenStore) { api.mallOrder(orderId) }

    suspend fun createOrder(addressId: String, productId: String, quantity: Int): MallOrder =
        apiCall(tokenStore) {
            api.createOrder(
                CreateOrderRequest(
                    addressId = addressId,
                    items = listOf(CreateOrderRequest.OrderItem(productId, quantity))
                )
            )
        }

    suspend fun advance(orderId: String) {
        apiCall(tokenStore) { api.advanceOrder(orderId) }
    }

    suspend fun deleteOrder(orderId: String) {
        apiCall(tokenStore) { api.deleteOrder(orderId) }
    }
}

/** 收货地址。 */
class AddressRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun list(): List<ShippingAddress> = apiCall(tokenStore) { api.addressList() }

    suspend fun default(): ShippingAddress? = runCatching {
        apiCall(tokenStore) { api.defaultAddress() }
    }.getOrNull()

    suspend fun save(request: SaveAddressRequest) {
        apiCall(tokenStore) { api.saveAddress(request) }
    }

    suspend fun setDefault(addressId: String) {
        apiCall(tokenStore) { api.setDefaultAddress(addressId) }
    }

    suspend fun delete(addressId: String) {
        apiCall(tokenStore) { api.deleteAddress(addressId) }
    }
}