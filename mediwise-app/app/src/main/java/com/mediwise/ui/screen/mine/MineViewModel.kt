package com.mediwise.ui.screen.mine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.local.ViewScopeStore
import com.mediwise.data.model.FamilyRelation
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
    /** 当前视角标签：我自已 / 某位家人 */
    val viewLabel: String = "我自己",
    /** 是否正在查看家人 */
    val viewingFamily: Boolean = false,
    /** 可切换的视角列表 */
    val viewOptions: List<ViewOption> = emptyList(),
    val showViewDialog: Boolean = false,
    val toast: String? = null
)

class MineViewModel(
    private val authRepository: AuthRepository,
    private val homeRepository: HomeRepository,
    private val familyRepository: FamilyRepository,
    private val viewScopeStore: ViewScopeStore
) : ViewModel() {

    private val _state = MutableStateFlow(
        MineUiState(
            nickName = authRepository.nickName ?: "App用户",
            accountId = authRepository.accountId ?: "",
            avatarUrl = authRepository.avatarUrl,
            viewLabel = viewScopeStore.viewLabel ?: "我自己",
            viewingFamily = !viewScopeStore.isSelfView(authRepository.accountId)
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

            // 拉取家人列表用于视角切换
            val relations = runCatching { familyRepository.relations() }.getOrDefault(emptyList())
            val selfId = authRepository.accountId.orEmpty()
            val options = if (selfId.isNotEmpty()) buildViewOptions(selfId, relations) else emptyList()

            _state.update {
                it.copy(
                    nickName = authRepository.nickName ?: it.nickName,
                    accountId = authRepository.accountId ?: it.accountId,
                    avatarUrl = authRepository.avatarUrl,
                    viewOptions = options,
                    viewLabel = viewScopeStore.viewLabel ?: "我自己",
                    viewingFamily = !viewScopeStore.isSelfView(selfId)
                )
            }
        }
    }

    fun openViewDialog() {
        if (_state.value.viewOptions.size <= 1) {
            _state.update { it.copy(toast = "还没有绑定家人，去「家庭关怀」添加") }
            return
        }
        _state.update { it.copy(showViewDialog = true) }
    }

    fun dismissViewDialog() = _state.update { it.copy(showViewDialog = false) }

    fun selectView(option: ViewOption) {
        val selfId = authRepository.accountId
        if (option.isSelf) {
            viewScopeStore.resetToSelf(selfId)
        } else {
            viewScopeStore.setView(option.userId, option.label)
        }
        _state.update {
            it.copy(
                showViewDialog = false,
                viewLabel = option.label,
                viewingFamily = !option.isSelf,
                toast = if (option.isSelf) "已切回我自己" else "已切换至${option.label}"
            )
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    fun logout() {
        viewScopeStore.clear()
        authRepository.logout()
    }
}
