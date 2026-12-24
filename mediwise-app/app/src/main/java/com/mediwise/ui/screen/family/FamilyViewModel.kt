package com.mediwise.ui.screen.family

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.FamilyPendingMedicine
import com.mediwise.data.model.FamilyRelation
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.FamilyRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class FamilyUiState(
    val loading: Boolean = true,
    val relations: List<FamilyRelation> = emptyList(),
    val inbox: List<FamilyPendingMedicine> = emptyList(),
    val sent: List<FamilyPendingMedicine> = emptyList(),
    val myAccountId: String = "",
    val bindInput: String = "",
    val binding: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null,
    val pendingActionId: Long? = null,
    val showScanner: Boolean = false,
    val showQrDialog: Boolean = false
) {
    val pendingInbox: List<FamilyPendingMedicine>
        get() = inbox.filter { it.status == null || it.status == "pending" }
}

class FamilyViewModel(
    private val familyRepository: FamilyRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(
        FamilyUiState(myAccountId = authRepository.accountId.orEmpty())
    )
    val state: StateFlow<FamilyUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val relationsDeferred = async { familyRepository.relations() }
                val inboxDeferred = async { familyRepository.inbox() }
                val sentDeferred = async { familyRepository.sent() }
                val relations = relationsDeferred.await()
                val inbox = inboxDeferred.await()
                val sent = sentDeferred.await()
                _state.update {
                    it.copy(
                        loading = false,
                        relations = relations,
                        inbox = inbox,
                        sent = sent,
                        myAccountId = authRepository.accountId ?: it.myAccountId
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    fun onBindInputChange(v: String) = _state.update { it.copy(bindInput = v) }

    fun openScanner() = _state.update { it.copy(showScanner = true) }

    fun closeScanner() = _state.update { it.copy(showScanner = false) }

    fun openQrDialog() = _state.update { it.copy(showQrDialog = true) }

    fun closeQrDialog() = _state.update { it.copy(showQrDialog = false) }

    fun bind() = bindTarget(_state.value.bindInput)

    fun onQrScanned(raw: String) {
        val target = FamilyQr.parseAccount(raw)
        _state.update { it.copy(showScanner = false) }
        if (target == null) {
            _state.update { it.copy(toast = "不是有效的家庭绑定二维码") }
            return
        }
        bindTarget(target)
    }

    fun bindTarget(rawTarget: String) {
        val s = _state.value
        val target = FamilyQr.parseAccount(rawTarget) ?: rawTarget.trim()
        if (target.isEmpty() || s.binding) return
        if (target == s.myAccountId) {
            _state.update { it.copy(toast = "不能绑定自己") }
            return
        }
        _state.update { it.copy(binding = true) }
        viewModelScope.launch {
            try {
                familyRepository.bind(target)
                _state.update { it.copy(binding = false, bindInput = "", toast = "绑定成功") }
                load()
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(binding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(binding = false, toast = e.toUserMessage(ErrorMessageConstants.BIND_FAILED)) }
            }
        }
    }

    fun unbind(relation: FamilyRelation) {
        viewModelScope.launch {
            try {
                familyRepository.unbind(relation.id)
                _state.update {
                    it.copy(
                        relations = it.relations.filter { r -> r.id != relation.id },
                        toast = "已解除绑定"
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.UNBIND_FAILED)) }
            }
        }
    }

    fun activate(pending: FamilyPendingMedicine) {
        _state.update { it.copy(pendingActionId = pending.id) }
        viewModelScope.launch {
            try {
                familyRepository.activate(pending.id)
                _state.update { it.copy(pendingActionId = null, toast = "已加入药箱") }
                load()
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(pendingActionId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(pendingActionId = null, toast = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
            }
        }
    }

    fun ignore(pending: FamilyPendingMedicine) {
        _state.update { it.copy(pendingActionId = pending.id) }
        viewModelScope.launch {
            try {
                familyRepository.ignore(pending.id)
                _state.update {
                    it.copy(
                        pendingActionId = null,
                        inbox = it.inbox.filter { p -> p.id != pending.id }
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(pendingActionId = null, toast = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
