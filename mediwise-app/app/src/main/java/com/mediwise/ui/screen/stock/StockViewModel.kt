package com.mediwise.ui.screen.stock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.LowStockItem
import com.mediwise.data.repository.StockRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class StockUiState(
    val loading: Boolean = true,
    val items: List<LowStockItem> = emptyList(),
    val thresholdDays: Int = 3,
    val warningCount: Int = 0,
    val error: String? = null,
    val unauthorized: Boolean = false
)

class StockViewModel(
    private val repository: StockRepository,
    private val targetUserId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(StockUiState())
    val state: StateFlow<StockUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val listDeferred = async { repository.list(targetUserId) }
                val summaryDeferred = async { repository.summary(targetUserId) }
                val items = listDeferred.await()
                val (threshold, count) = summaryDeferred.await()
                _state.update {
                    it.copy(
                        loading = false,
                        items = items,
                        thresholdDays = threshold,
                        warningCount = count
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }
}
