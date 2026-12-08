package com.mediwise.data.remote

import com.mediwise.BuildConfig
import com.mediwise.data.local.TokenStore
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 统一发起请求并拆解 {code,message,data} 外壳。
 * - HTTP 401：清除本地登录态后抛出 [UnauthorizedException]，由上层引导重新登录
 * - code != 0：抛出 [ApiException]，携带后端 message
 * - 网络异常：抛出 [NetworkException]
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
        throw NetworkException("网络连接失败，请检查网络", e)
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
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStore))
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
