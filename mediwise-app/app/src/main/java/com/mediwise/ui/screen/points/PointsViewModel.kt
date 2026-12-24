package com.mediwise.ui.screen.points

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.PointsLog
import com.mediwise.data.model.PointsWallet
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

data class PointsUiState(
    val loading: Boolean = true,
    val wallet: PointsWallet? = null,
    val logs: List<PointsLog> = emptyList(),
    val error: String? = null,
    val unauthorized: Boolean = false
)

class PointsViewModel(private val api: ApiService) : ViewModel() {

    private val _state = MutableStateFlow(PointsUiState())
    val state: StateFlow<PointsUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val walletDeferred = async { apiCall { api.wallet() } }
                val logsDeferred = async { apiCall { api.pointsLogs() } }
                val wallet = walletDeferred.await()
                val logs = logsDeferred.await()
                _state.update { it.copy(loading = false, wallet = wallet, logs = logs) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }
}
