package com.mediwise.ui.screen.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.MedicineRecipient
import com.mediwise.data.model.buildMedicineRecipients
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.FamilyRepository
import com.mediwise.data.repository.HomeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MineUiState(
    val nickName: String = "App用户",
    val accountId: String = "",
    val avatarUrl: String? = null,
    val points: Int? = null,
    /** 「用药管理」分组下方的 4 个页面查看谁的数据，null 表示我自己 */
    val scopeOptions: List<MedicineRecipient> = listOf(MedicineRecipient(null, "我自己")),
    val selectedScope: MedicineRecipient = MedicineRecipient(null, "我自己"),
    val toast: String? = null
)

class MineViewModel(
    private val authRepository: AuthRepository,
    private val homeRepository: HomeRepository,
    private val familyRepository: FamilyRepository
) : ViewModel() {

    private val _state = MutableStateFlow(
        MineUiState(
            nickName = authRepository.nickName ?: "App用户",
            accountId = authRepository.accountId ?: "",
            avatarUrl = authRepository.avatarUrl
        )
    )
    val state: StateFlow<MineUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            // 从服务端刷新资料，确保头像/昵称与个人信息页修改同步
            runCatching { authRepository.refreshProfile() }

            runCatching { homeRepository.loadWallet() }
                .onSuccess { wallet ->
                    _state.update { it.copy(points = wallet.pointsBalance) }
                }

            val relations = runCatching { familyRepository.relations() }.getOrDefault(emptyList())
            val options = buildMedicineRecipients(authRepository.accountId, relations)
            _state.update { current ->
                val nextScope = options.firstOrNull { it.userId == current.selectedScope.userId }
                    ?: options.first()
                current.copy(
                    nickName = authRepository.nickName ?: current.nickName,
                    accountId = authRepository.accountId ?: current.accountId,
                    avatarUrl = authRepository.avatarUrl,
                    scopeOptions = options,
                    selectedScope = nextScope
                )
            }
        }
    }

    fun selectScope(option: MedicineRecipient) {
        _state.update { current ->
            val matched = current.scopeOptions.firstOrNull { it.userId == option.userId }
                ?: current.scopeOptions.first()
            current.copy(selectedScope = matched)
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    fun logout() {
        authRepository.logout()
    }
}
