package com.mediwise.ui.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.Dashboard
import com.mediwise.data.model.PointsWallet
import com.mediwise.data.model.ReminderItem
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.HomeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val dashboard: Dashboard? = null,
    val wallet: PointsWallet? = null,
    val error: String? = null,
    val unauthorized: Boolean = false,
    /** 打卡成功后的一次性提示 */
    val toast: String? = null,
    val takingId: Long? = null
) {
    val reminders: List<ReminderItem> get() = dashboard?.reminders.orEmpty()
    val takenCount: Int get() = dashboard?.takenCount ?: 0
    val totalCount: Int get() = dashboard?.totalReminders ?: 0
    val overdueCount: Int get() = dashboard?.overdueCount ?: 0
}

class HomeViewModel(private val homeRepository: HomeRepository) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    fun load(isRefresh: Boolean = false) {
        if (isRefresh) {
            _state.update { it.copy(refreshing = true, error = null) }
        } else {
            _state.update { it.copy(loading = true, error = null) }
        }
        viewModelScope.launch {
            try {
                val dashboard = homeRepository.loadDashboard()
                val wallet = runCatching { homeRepository.loadWallet() }.getOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        dashboard = dashboard,
                        wallet = wallet,
                        error = null
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, refreshing = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.message) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.message) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, refreshing = false, error = e.message ?: "加载失败")
                }
            }
        }
    }

    /** 服药打卡：成功后刷新看板，让状态与积分同步。 */
    fun takeMedicine(reminderId: Long) {
        if (_state.value.takingId != null) return
        _state.update { it.copy(takingId = reminderId) }
        viewModelScope.launch {
            try {
                val result = homeRepository.takeMedicine(reminderId)
                val delta = (result["pointsDelta"] as? Number)?.toInt() ?: 0
                val balance = (result["pointsBalance"] as? Number)?.toInt()
                _state.update {
                    it.copy(
                        takingId = null,
                        toast = if (delta > 0) "打卡成功，积分 +$delta" else "今日已打卡",
                        wallet = balance?.let { b ->
                            (it.wallet ?: PointsWallet()).copy(pointsBalance = b)
                        } ?: it.wallet
                    )
                }
                load(isRefresh = true)
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(takingId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(takingId = null, toast = e.message ?: "打卡失败") }
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = null) }
    }
}
