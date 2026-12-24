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
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

/** 漏服接口按日拆开的本周明细。 */
data class DayStat(
    val date: String,
    val total: Int,
    val taken: Int,
    val missed: Int
)

data class HistoryUiState(
    val loading: Boolean = true,
    val history: List<Map<String, Any?>> = emptyList(),
    val missedStats: Map<String, Any?> = emptyMap(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val days: Int = 7
) {
    val missedCount: Int get() = missedStats["missedCount"].asInt()
    val takenCount: Int get() = missedStats["takenCount"].asInt()
    val totalCount: Int get() = missedStats["totalReminders"].asInt()
    val onTimeRate: Double get() = missedStats["onTimeRate"].asDouble()
    val dailyStats: List<DayStat> get() = parseDailyStats(missedStats["dailyStats"])
}

/**
 * 服药记录 / 漏服统计。对应小程序 pages/history 与 pages/missed-stats。
 *
 * 历史接口只返回已打卡日志；漏服数字和按日柱来自 missed-stats，口径是本周一至今。
 */
class HistoryViewModel(
    private val api: ApiService,
    private val targetUserId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    fun load(days: Int = _state.value.days) {
        val keepContent = _state.value.history.isNotEmpty() || _state.value.missedStats.isNotEmpty()
        _state.update { it.copy(loading = !keepContent, error = null, days = days) }
        viewModelScope.launch {
            try {
                val historyDeferred = async { apiCall { api.history(days, targetUserId) } }
                val missedDeferred = async { apiCall { api.missedStats(targetUserId) } }
                val history = historyDeferred.await()
                val missed = missedDeferred.await()
                _state.update {
                    it.copy(loading = false, history = history, missedStats = missed)
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }
}

private fun Any?.asInt(): Int = when (this) {
    is Number -> toInt()
    is String -> toIntOrNull() ?: 0
    else -> 0
}

private fun Any?.asDouble(): Double = when (this) {
    is Number -> toDouble()
    is String -> toDoubleOrNull() ?: 0.0
    else -> 0.0
}

@Suppress("UNCHECKED_CAST")
private fun parseDailyStats(raw: Any?): List<DayStat> {
    val rows = raw as? List<*> ?: return emptyList()
    return rows.mapNotNull { row ->
        val map = row as? Map<String, Any?> ?: return@mapNotNull null
        val date = map["date"]?.toString()?.take(10) ?: return@mapNotNull null
        DayStat(
            date = date,
            total = map["total"].asInt(),
            taken = map["taken"].asInt(),
            missed = map["missed"].asInt().coerceAtLeast(0)
        )
    }
}
