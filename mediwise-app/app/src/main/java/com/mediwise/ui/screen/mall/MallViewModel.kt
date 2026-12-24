package com.mediwise.ui.screen.mall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.MallOrder
import com.mediwise.data.model.MallProduct
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AddressRepository
import com.mediwise.data.repository.MallRepository
import com.mediwise.data.repository.PointsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class MallUiState(
    val loading: Boolean = true,
    val products: List<MallProduct> = emptyList(),
    val orders: List<MallOrder> = emptyList(),
    val points: Int = 0,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null,
    val redeemingProductId: String? = null,
    /** 无收货地址时提示用户先添加 */
    val needAddress: Boolean = false
)

class MallViewModel(
    private val mallRepository: MallRepository,
    private val addressRepository: AddressRepository,
    private val pointsRepository: PointsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MallUiState())
    val state: StateFlow<MallUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val productsDeferred = async { mallRepository.products() }
                val ordersDeferred = async { mallRepository.orders() }
                val walletDeferred = async { pointsRepository.wallet() }
                val products = productsDeferred.await()
                val orders = ordersDeferred.await()
                val wallet = walletDeferred.await()
                _state.update {
                    it.copy(
                        loading = false,
                        products = products.filter { p -> p.status != "off" },
                        orders = orders,
                        points = wallet.pointsBalance
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    /**
     * 兑换商品：积分换积分商城商品。
     * 需要先用默认收货地址下单，后端会自动扣减积分。
     */
    fun redeem(product: MallProduct) {
        if (_state.value.redeemingProductId != null) return
        _state.update { it.copy(redeemingProductId = product.productId) }
        viewModelScope.launch {
            try {
                val address = addressRepository.default()
                if (address == null) {
                    _state.update {
                        it.copy(redeemingProductId = null, needAddress = true, toast = "请先添加收货地址")
                    }
                    return@launch
                }
                mallRepository.createOrder(
                    addressId = address.addressId,
                    productId = product.productId,
                    quantity = 1
                )
                _state.update {
                    it.copy(redeemingProductId = null, toast = "兑换成功，可在订单中查看")
                }
                load()
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(redeemingProductId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(redeemingProductId = null, toast = e.toUserMessage(ErrorMessageConstants.REDEEM_FAILED))
                }
            }
        }
    }

    /** 模拟支付/推进订单状态。 */
    fun advance(order: MallOrder) {
        viewModelScope.launch {
            try {
                mallRepository.advance(order.orderId)
                _state.update { it.copy(toast = "订单状态已更新") }
                load()
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
            }
        }
    }

    fun deleteOrder(order: MallOrder) {
        viewModelScope.launch {
            try {
                mallRepository.deleteOrder(order.orderId)
                _state.update { it.copy(orders = it.orders.filter { o -> o.orderId != order.orderId }) }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.DELETE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null, needAddress = false) }
}
