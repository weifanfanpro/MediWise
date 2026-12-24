package com.mediwise.ui.screen.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.repository.AuthRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

/** 登录页模式 */
enum class AuthMode { LOGIN, REGISTER }

data class LoginUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val account: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val nickName: String = "",
    /** 7 天免登录：勾选后保持会话并记住账号密码 */
    val rememberLogin: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null
) {
    /** 账号：4-32 位字母/数字/下划线 */
    val accountValid: Boolean
        get() = Regex("^[a-zA-Z0-9_]{4,32}$").matches(account.trim())

    /** 密码：6-32 位 */
    val passwordValid: Boolean get() = password.length in 6..32

    val passwordMatch: Boolean get() = password == confirmPassword

    val canSubmit: Boolean
        get() = !loading && accountValid && passwordValid &&
            (mode == AuthMode.LOGIN || passwordMatch)

    /** 实时表单提示 */
    val formHint: String?
        get() = when {
            account.isNotEmpty() && !accountValid -> "账号需为 4-32 位字母、数字或下划线"
            password.isNotEmpty() && !passwordValid -> "密码长度需为 6-32 位"
            mode == AuthMode.REGISTER && confirmPassword.isNotEmpty() && !passwordMatch ->
                "两次输入的密码不一致"
            else -> null
        }
}

class LoginViewModel(private val authRepository: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(
        LoginUiState(
            // 进入页即回填「免登录」记住的账号密码
            account = authRepository.rememberedAccount.orEmpty(),
            password = authRepository.rememberedPassword.orEmpty(),
            rememberLogin = authRepository.rememberLogin
        )
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    /**
     * 登录成功事件。用 Channel 而非 State：State 会因重组/重新订阅被重复消费，
     * 导致页面反复跳转闪烁。
     */
    private val _loggedIn = Channel<Unit>(Channel.BUFFERED)
    val loggedIn: Flow<Unit> = _loggedIn.receiveAsFlow()

    /**
     * 进入 App 时若本地已有 token，发送登录完成事件并返回 true。
     * 由调用方（LoginScreen）在 LaunchedEffect(Unit) 中执行一次。
     */
    fun skipIfLoggedIn(): Boolean {
        val loggedIn = authRepository.isLoggedIn
        if (loggedIn) {
            _loggedIn.trySend(Unit)
        }
        return loggedIn
    }

    fun switchMode(mode: AuthMode) {
        _state.update {
            it.copy(mode = mode, error = null, confirmPassword = "", nickName = "")
        }
    }

    fun onAccountChange(v: String) = _state.update { it.copy(account = v, error = null) }
    fun onPasswordChange(v: String) = _state.update { it.copy(password = v, error = null) }
    fun onConfirmPasswordChange(v: String) =
        _state.update { it.copy(confirmPassword = v, error = null) }
    fun onNickNameChange(v: String) = _state.update { it.copy(nickName = v) }
    fun onRememberLoginChange(v: Boolean) = _state.update { it.copy(rememberLogin = v) }

    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            try {
                if (s.mode == AuthMode.LOGIN) {
                    authRepository.login(s.account, s.password, s.rememberLogin)
                } else {
                    authRepository.register(s.account, s.password, s.nickName, s.rememberLogin)
                }
                _state.update { it.copy(loading = false) }
                // 仅在此处发送一次跳转事件
                _loggedIn.send(Unit)
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED)) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.OPERATION_FAILED))
                }
            }
        }
    }

    fun consumeError() {
        _state.update { it.copy(error = null) }
    }
}
