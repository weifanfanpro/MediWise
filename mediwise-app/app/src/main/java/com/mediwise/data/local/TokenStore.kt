package com.mediwise.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 本地持久化：token、设备号、用户资料。
 * 使用同步的 SharedPreferences，保证 OkHttp 拦截器能同步读取 token。
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 登录态的进程内缓存。
     *
     * 以 SharedPreferences 中的 token 为初始值，之后由 [token] 的 setter 和 [clearSession] 主动维护，
     * 这样导航层可以用 Flow 订阅登录态变化，而不必轮询读取磁盘。
     */
    private val _isLoggedIn = MutableStateFlow(!prefs.getString(KEY_TOKEN, null).isNullOrEmpty())

    /**
     * 登录态变化流，供导航层统一监听。
     *
     * 任意页面触发的 401（内部会清 session）、以及「我的」页的主动退出，
     * 都会经由 [isLoggedInFlow] 通知到同一个订阅点。
     */
    val isLoggedInFlow: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_TOKEN) else putString(KEY_TOKEN, value)
            }.apply()
            // token 是登录态的唯一判据，写入后立即广播
            _isLoggedIn.value = !value.isNullOrEmpty()
        }

    var accountId: String?
        get() = prefs.getString(KEY_ACCOUNT_ID, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_ACCOUNT_ID) else putString(KEY_ACCOUNT_ID, value)
            }.apply()
        }

    var nickName: String?
        get() = prefs.getString(KEY_NICK_NAME, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_NICK_NAME) else putString(KEY_NICK_NAME, value)
            }.apply()
        }

    var avatarUrl: String?
        get() = prefs.getString(KEY_AVATAR, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_AVATAR) else putString(KEY_AVATAR, value)
            }.apply()
        }

    /** 登录账号（不含 app_ 前缀），展示用 */
    var account: String?
        get() = prefs.getString(KEY_ACCOUNT, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_ACCOUNT) else putString(KEY_ACCOUNT, value)
            }.apply()
        }

    /**
     * 是否勾选「7 天免登录」。
     * 勾选后：会话 token 持久化（后端 JWT 亦为 7 天），并本地记住账号密码便于表单回填。
     */
    var rememberLogin: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER_LOGIN, true)
        set(value) {
            prefs.edit().putBoolean(KEY_REMEMBER_LOGIN, value).apply()
            if (!value) {
                clearRememberedCredentials()
            }
        }

    /** 记住的登录账号（clearSession 不会清掉，除非取消免登录）。 */
    var rememberedAccount: String?
        get() = prefs.getString(KEY_REMEMBERED_ACCOUNT, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_REMEMBERED_ACCOUNT)
                else putString(KEY_REMEMBERED_ACCOUNT, value)
            }.apply()
        }

    /** 记住的登录密码，仅本机 SharedPreferences，不上传。 */
    var rememberedPassword: String?
        get() = prefs.getString(KEY_REMEMBERED_PASSWORD, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_REMEMBERED_PASSWORD)
                else putString(KEY_REMEMBERED_PASSWORD, value)
            }.apply()
        }

    /** 登录成功后按勾选结果写入 / 清除记住的凭据。 */
    fun saveRememberedCredentials(account: String, password: String, remember: Boolean) {
        rememberLogin = remember
        if (remember) {
            rememberedAccount = account.trim()
            rememberedPassword = password
        } else {
            clearRememberedCredentials()
        }
    }

    fun clearRememberedCredentials() {
        prefs.edit()
            .remove(KEY_REMEMBERED_ACCOUNT)
            .remove(KEY_REMEMBERED_PASSWORD)
            .apply()
    }

    var phone: String?
        get() = prefs.getString(KEY_PHONE, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_PHONE) else putString(KEY_PHONE, value)
            }.apply()
        }

    var email: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrEmpty()) remove(KEY_EMAIL) else putString(KEY_EMAIL, value)
            }.apply()
        }

    /**
     * 设备号：App 首次启动生成并永久保存，作为 App 端登录账号依据。
     * 卸载重装后会变化，属于预期行为。
     */
    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrEmpty()) return existing
            val generated = "android-" + java.util.UUID.randomUUID().toString().replace("-", "")
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }

    /** 当前是否已登录（同步读取，拦截器与仓库层直接使用）。 */
    val isLoggedIn: Boolean get() = !token.isNullOrEmpty()

    /**
     * 清除会话：token 与用户资料一起清空，并广播登录态变化。
     * 若开启了免登录，账号密码凭据保留，方便再次登录时回填。
     */
    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_ACCOUNT_ID)
            .remove(KEY_NICK_NAME)
            .remove(KEY_AVATAR)
            .remove(KEY_ACCOUNT)
            .remove(KEY_PHONE)
            .remove(KEY_EMAIL)
            .apply()
        _isLoggedIn.value = false
    }

    private companion object {
        const val PREFS_NAME = "mediwise_prefs"
        const val KEY_TOKEN = "token"
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_NICK_NAME = "nick_name"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_ACCOUNT = "account"
        const val KEY_PHONE = "phone"
        const val KEY_EMAIL = "email"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_REMEMBER_LOGIN = "remember_login"
        const val KEY_REMEMBERED_ACCOUNT = "remembered_account"
        const val KEY_REMEMBERED_PASSWORD = "remembered_password"
    }
}
