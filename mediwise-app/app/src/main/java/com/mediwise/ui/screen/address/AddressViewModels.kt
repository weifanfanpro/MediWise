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
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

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
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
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
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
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
                _state.update { it.copy(deletingId = null, toast = e.toUserMessage(ErrorMessageConstants.DELETE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/** 地址标签可选值 */
val ADDRESS_TAG_OPTIONS = listOf("家", "公司", "学校", "其他")

data class AddressEditUiState(
    val addressId: String? = null,
    val receiver: String = "",
    val phone: String = "",
    val region: String = "",
    val detail: String = "",
    val tag: String = "家",
    val isDefault: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val saved: Boolean = false
) {
    val canSave: Boolean
        get() = !loading && receiver.isNotBlank() && phone.isNotBlank() &&
            region.isNotBlank() && detail.isNotBlank() && !saving
}

class AddressEditViewModel(
    private val repository: AddressRepository,
    private val editAddressId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        AddressEditUiState(
            addressId = editAddressId,
            loading = !editAddressId.isNullOrBlank()
        )
    )
    val state: StateFlow<AddressEditUiState> = _state.asStateFlow()

    init {
        if (!editAddressId.isNullOrBlank()) {
            loadExisting(editAddressId)
        }
    }

    private fun loadExisting(addressId: String) {
        viewModelScope.launch {
            try {
                val existing = repository.list().firstOrNull { it.addressId == addressId }
                if (existing == null) {
                    _state.update {
                        it.copy(loading = false, error = "地址不存在或已删除")
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        loading = false,
                        addressId = existing.addressId,
                        receiver = existing.receiver.orEmpty(),
                        phone = existing.phone.orEmpty(),
                        region = existing.region.orEmpty(),
                        detail = existing.detail.orEmpty(),
                        tag = existing.tag?.takeIf { t -> t.isNotBlank() } ?: "家",
                        isDefault = existing.isDefault == true,
                        error = null
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_ADDRESS_FAILED))
                }
            }
        }
    }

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
                _state.update { it.copy(saving = false, error = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED)) }
            }
        }
    }
}
