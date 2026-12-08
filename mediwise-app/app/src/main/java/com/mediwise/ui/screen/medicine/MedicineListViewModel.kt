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

data class MedicineListUiState(
    val loading: Boolean = true,
    val medicines: List<UserMedicine> = emptyList(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val deletingId: Long? = null,
    val toast: String? = null
)

class MedicineListViewModel(private val repository: MedicineRepository) : ViewModel() {

    private val _state = MutableStateFlow(MedicineListUiState())
    val state: StateFlow<MedicineListUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.list()
                _state.update { it.copy(loading = false, medicines = list) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, error = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "加载失败") }
            }
        }
    }

    fun delete(id: Long) {
        _state.update { it.copy(deletingId = id) }
        viewModelScope.launch {
            try {
                repository.delete(id)
                val list = runCatching { repository.list() }.getOrDefault(emptyList())
                _state.update {
                    it.copy(deletingId = null, medicines = list, toast = "已删除")
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(deletingId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(deletingId = null, toast = e.message ?: "删除失败") }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
