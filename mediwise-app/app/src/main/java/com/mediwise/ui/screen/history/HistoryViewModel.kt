package com.mediwise.ui.screen.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.remote.apiCall
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    val loading: Boolean = true,
    val history: List<Map<String, Any?>> = emptyList(),
    val missedStats: Map<String, Any?> = emptyMap(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val days: Int = 7
) {
    val missedCount: Int get() = (missedStats["missedCount"] as? Number)?.toInt() ?: 0
    val takenCount: Int get() = (missedStats["takenCount"] as? Number)?.toInt() ?: 0
    val totalCount: Int get() = (missedStats["totalReminders"] as? Number)?.toInt() ?: 0
    val onTimeRate: Double get() = (missedStats["onTimeRate"] as? Number)?.toDouble() ?: 0.0
}

/**
 * 服药记录 / 漏服统计。对应小程序 pages/history 与 pages/missed-stats。
 */
class HistoryViewModel(private val api: ApiService) : ViewModel() {

    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    fun load(days: Int = _state.value.days) {
        _state.update { it.copy(loading = true, error = null, days = days) }
        viewModelScope.launch {
            try {
                val historyDeferred = async { apiCall { api.history(days) } }
                val missedDeferred = async { apiCall { api.missedStats() } }
                val history = historyDeferred.await()
                val missed = missedDeferred.await()
                _state.update {
                    it.copy(loading = false, history = history, missedStats = missed)
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "加载失败") }
            }
        }
    }
}
