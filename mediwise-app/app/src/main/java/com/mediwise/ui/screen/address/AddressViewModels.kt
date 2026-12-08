package com.mediwise.ui.screen.address

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.SaveAddressRequest
import com.mediwise.data.model.ShippingAddress
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AddressRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddressListUiState(
    val loading: Boolean = true,
    val addresses: List<ShippingAddress> = emptyList(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val deletingId: String? = null,
    val toast: String? = null
)

class AddressListViewModel(private val repository: AddressRepository) : ViewModel() {

    private val _state = MutableStateFlow(AddressListUiState())
    val state: StateFlow<AddressListUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.list()
                _state.update { it.copy(loading = false, addresses = list) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "加载失败") }
            }
        }
    }

    fun setDefault(address: ShippingAddress) {
        viewModelScope.launch {
            try {
                repository.setDefault(address.addressId)
                load()
                _state.update { it.copy(toast = "已设为默认地址") }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.message ?: "操作失败") }
            }
        }
    }

    fun delete(address: ShippingAddress) {
        _state.update { it.copy(deletingId = address.addressId) }
        viewModelScope.launch {
            try {
                repository.delete(address.addressId)
                val list = runCatching { repository.list() }.getOrDefault(emptyList())
                _state.update { it.copy(deletingId = null, addresses = list, toast = "已删除") }
            } catch (e: Exception) {
                _state.update { it.copy(deletingId = null, toast = e.message ?: "删除失败") }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

data class AddressEditUiState(
    val addressId: String? = null,
    val receiver: String = "",
    val phone: String = "",
    val region: String = "",
    val detail: String = "",
    val tag: String = "家",
    val isDefault: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val saved: Boolean = false
) {
    val canSave: Boolean
        get() = receiver.isNotBlank() && phone.isNotBlank() &&
            region.isNotBlank() && detail.isNotBlank() && !saving
}

class AddressEditViewModel(
    private val repository: AddressRepository,
    existing: ShippingAddress? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        existing?.let {
            AddressEditUiState(
                addressId = it.addressId,
                receiver = it.receiver.orEmpty(),
                phone = it.phone.orEmpty(),
                region = it.region.orEmpty(),
                detail = it.detail.orEmpty(),
                tag = it.tag ?: "家",
                isDefault = it.isDefault == true
            )
        } ?: AddressEditUiState()
    )
    val state: StateFlow<AddressEditUiState> = _state.asStateFlow()

    fun setReceiver(v: String) = _state.update { it.copy(receiver = v) }
    fun setPhone(v: String) = _state.update { it.copy(phone = v) }
    fun setRegion(v: String) = _state.update { it.copy(region = v) }
    fun setDetail(v: String) = _state.update { it.copy(detail = v) }
    fun setTag(v: String) = _state.update { it.copy(tag = v) }
    fun setDefault(v: Boolean) = _state.update { it.copy(isDefault = v) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                repository.save(
                    SaveAddressRequest(
                        addressId = s.addressId,
                        receiver = s.receiver.trim(),
                        phone = s.phone.trim(),
                        region = s.region.trim(),
                        detail = s.detail.trim(),
                        tag = s.tag,
                        isDefault = s.isDefault
                    )
                )
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(saving = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "保存失败") }
            }
        }
    }
}
