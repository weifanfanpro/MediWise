package com.mediwise.ui.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.Dashboard
import com.mediwise.data.model.PointsWallet
import com.mediwise.data.model.ReminderItem
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.HomeRepository
import com.mediwise.notification.ReminderNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val dashboard: Dashboard? = null,
    val wallet: PointsWallet? = null,
    /** 问候用语中的称呼：昵称优先，否则账号 */
    val displayName: String = "智药用户",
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

class HomeViewModel(
    private val homeRepository: HomeRepository,
    private val authRepository: AuthRepository,
    private val reminderNotifier: ReminderNotifier? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        HomeUiState(displayName = resolveDisplayName())
    )
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    fun load(isRefresh: Boolean = false) {
        if (isRefresh) {
            _state.update { it.copy(refreshing = true, error = null, displayName = resolveDisplayName()) }
        } else {
            _state.update { it.copy(loading = true, error = null, displayName = resolveDisplayName()) }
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
                        displayName = resolveDisplayName(),
                        error = null
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, refreshing = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, refreshing = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED))
                }
            }
        }
    }

    /**
     * 服药打卡：仅「待服」窗口可打；成功后取消当日准点闹钟并刷新看板。
     */
    fun takeMedicine(reminderId: Long) {
        if (_state.value.takingId != null) return
        val item = _state.value.reminders.firstOrNull { it.id == reminderId }
        if (item != null && item.status != "due") {
            val tip = when (item.status) {
                "notYet" -> "还未到服药时间，请于 ${item.time ?: ""} 前后30分钟内打卡"
                "overdue" -> "已超过打卡窗口，本次提醒已逾期"
                "taken" -> "今日已打卡"
                else -> "当前不可打卡"
            }
            _state.update { it.copy(toast = tip) }
            return
        }
        _state.update { it.copy(takingId = reminderId) }
        viewModelScope.launch {
            try {
                val result = homeRepository.takeMedicine(reminderId)
                val delta = (result["pointsDelta"] as? Number)?.toInt() ?: 0
                val balance = (result["pointsBalance"] as? Number)?.toInt()
                // 打卡成功：取消当日闹钟，避免到点再响
                if (item != null) {
                    reminderNotifier?.onCheckedIn(item)
                } else {
                    reminderNotifier?.onCheckedIn(
                        ReminderItem(id = reminderId, status = "taken")
                    )
                }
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
                _state.update { it.copy(takingId = null, toast = e.toUserMessage(ErrorMessageConstants.CHECKIN_FAILED)) }
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toast = null) }
    }

    private fun resolveDisplayName(): String =
        authRepository.nickName?.takeIf { it.isNotBlank() }
            ?: authRepository.account?.takeIf { it.isNotBlank() }
            ?: "智药用户"
}
