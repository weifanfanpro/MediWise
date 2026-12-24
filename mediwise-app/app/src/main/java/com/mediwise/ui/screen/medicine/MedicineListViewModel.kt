package com.mediwise.ui.screen.medicine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.UserMedicine
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class MedicineListUiState(
    val loading: Boolean = true,
    val medicines: List<UserMedicine> = emptyList(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val deletingId: Long? = null,
    val toast: String? = null
)

class MedicineListViewModel(
    private val repository: MedicineRepository,
    private val targetUserId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(MedicineListUiState())
    val state: StateFlow<MedicineListUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.list(targetUserId)
                _state.update { it.copy(loading = false, medicines = list) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    fun delete(id: Long) {
        if (targetUserId != null) return
        _state.update { it.copy(deletingId = id) }
        viewModelScope.launch {
            try {
                repository.delete(id)
                val list = runCatching { repository.list(targetUserId) }.getOrDefault(emptyList())
                _state.update {
                    it.copy(deletingId = null, medicines = list, toast = "已删除")
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(deletingId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(deletingId = null, toast = e.toUserMessage(ErrorMessageConstants.DELETE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
