package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.AppLoginRequest
import com.mediwise.data.model.AppRegisterRequest
import com.mediwise.data.model.LoginResult
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 登录、注册与账号状态。
 * App 端使用账号密码，不依赖微信。
 */
class AuthRepository(
    private val api: ApiService,
    private val tokenStore: TokenStore
) {

    /**
     * 登出专用的后台作用域。
     * 退出登录时页面会立即跳回登录页，调用方 ViewModel 随之销毁，
     * 用独立的 SupervisorJob 才能在销毁后仍把请求发完。
     */
    private val logoutScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val isLoggedIn: Boolean get() = tokenStore.isLoggedIn
    val accountId: String? get() = tokenStore.accountId
    val nickName: String? get() = tokenStore.nickName
    val avatarUrl: String? get() = tokenStore.avatarUrl

    /** 账号密码登录。 */
    suspend fun login(account: String, password: String): LoginResult {
        val result = apiCall(tokenStore) {
            api.appLogin(AppLoginRequest(account = account.trim(), password = password))
        }
        persist(result)
        return result
    }

    /** 注册成功后直接拿到 token，无需再登录一次。 */
    suspend fun register(account: String, password: String, nickName: String?): LoginResult {
        val result = apiCall(tokenStore) {
            api.appRegister(
                AppRegisterRequest(
                    account = account.trim(),
                    password = password,
                    nickName = nickName?.trim()?.ifBlank { null }
                )
            )
        }
        persist(result)
        return result
    }

    /** 用已保存的 token 校验会话并刷新资料。 */
    suspend fun refreshProfile() {
        val user = apiCall(tokenStore) { api.me() }
        tokenStore.accountId = user.id
        tokenStore.nickName = user.nickName
        tokenStore.avatarUrl = user.avatarUrl
    }

    /**
     * 退出登录。
     *
     * 先取 token 并清空本地登录态，再异步通知服务端注销会话：
     * - 本地状态立即失效，用户不必等网络；
     * - 服务端会话删除失败（离线、服务异常）也不影响本地退出，token 最迟随有效期自然过期。
     */
    fun logout() {
        val token = tokenStore.token
        tokenStore.clearSession()
        if (token.isNullOrEmpty()) return
        logoutScope.launch {
            try {
                api.logout()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 服务端注销是尽力而为，失败无需打扰用户
            }
        }
    }

    private fun persist(result: LoginResult) {
        tokenStore.token = result.token
        tokenStore.accountId = result.user.id
        tokenStore.nickName = result.user.nickName
        tokenStore.avatarUrl = result.user.avatarUrl
    }
}
