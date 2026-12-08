package com.mediwise.data.remote

import com.mediwise.data.local.TokenStore
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 为每个请求注入 Bearer token（对齐后端 JwtInterceptor 的鉴权方式）。
 * 登录接口本身不需要 token，没有 token 时直接放行。
 */
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = tokenStore.token
        val request = if (token.isNullOrEmpty()) {
            original
        } else {
            original.newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        }
        return chain.proceed(request)
    }
}
