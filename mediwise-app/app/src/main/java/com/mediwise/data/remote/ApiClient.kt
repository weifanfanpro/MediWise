package com.mediwise.data.remote

import com.mediwise.BuildConfig
import com.mediwise.data.local.TokenStore
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * 统一发起请求并拆解 {code,message,data} 外壳。
 * - HTTP 401：清除本地登录态后抛出 [UnauthorizedException]，由上层引导重新登录
 * - code != 0：抛出 [ApiException]，携带后端 message
 * - 网络异常：抛出 [NetworkException]（区分超时 / 连不上 / 其它）
 *
 * 注意：401 时必须清除 token。否则上层跳回登录页后，
 * 登录页会因 isLoggedIn 仍为 true 再次跳回主界面，形成来回闪烁。
 */
suspend fun <T> apiCall(
    tokenStore: TokenStore? = null,
    block: suspend () -> ApiResponse<T>
): T {
    val response = try {
        block()
    } catch (e: retrofit2.HttpException) {
        if (e.code() == 401) {
            tokenStore?.clearSession()
            throw UnauthorizedException()
        }
        throw NetworkException("请求失败（${e.code()}）", e)
    } catch (e: IOException) {
        val hostHint = runCatching { BuildConfig.API_BASE_URL }.getOrDefault("")
        // 区分连接超时（到不了后端）与读超时（后端处理慢，如识药 / AI）
        val msg = when (e) {
            is SocketTimeoutException -> {
                val detail = e.message.orEmpty()
                if (detail.contains("failed to connect", ignoreCase = true) ||
                    detail.contains("connect timed out", ignoreCase = true)
                ) {
                    "连接服务器超时（$hostHint）。请确认后端已启动，并执行 adb reverse tcp:8080 tcp:8080 后重试"
                } else {
                    "请求超时，请稍后重试（扫药识别 / AI 咨询耗时可能较长）"
                }
            }
            is ConnectException ->
                "连不上服务器（$hostHint）。请确认电脑后端已启动，并执行 adb reverse tcp:8080 tcp:8080"
            is UnknownHostException ->
                "无法解析服务器地址，请检查 local.properties 的 api.base.url 后重新安装 App"
            else -> "网络连接失败，请检查网络（${e.javaClass.simpleName}）"
        }
        throw NetworkException(msg, e)
    }
    // 后端也可能用 HTTP 200 + 业务码 401 / 1001 / 1002 表示未登录或 token 过期
    if (response.code == 401 || response.code == 1001 || response.code == 1002) {
        tokenStore?.clearSession()
        throw UnauthorizedException()
    }
    if (!response.isSuccess) {
        throw ApiException(response.code, resolveErrorMessage(response.code, response.message))
    }
    @Suppress("UNCHECKED_CAST")
    return response.data ?: Unit as T
}

class UnauthorizedException : Exception("登录已过期，请重新登录")

class NetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 构造 Retrofit 客户端。 */
object ApiClient {

    fun create(tokenStore: TokenStore): ApiService {
        val logging = HttpLoggingInterceptor().apply {
            // 识药会传多图 multipart：打 BODY 会把整图写入日志，极易拖垮请求甚至假超时
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.HEADERS
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStore))
            .addInterceptor(logging)
            // 识药 vision 后端默认 180s，客户端须留缓冲，避免服务端仍在跑、App 已断
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(210, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(240, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
