package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.UpdateProfileRequest
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 用户资料：昵称、头像。
 */
class UserRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    /** 仅更新昵称（兼容旧调用）。 */
    suspend fun updateNickName(nickName: String) {
        updateProfile(nickName = nickName)
    }

    /**
     * 更新个人资料。传入的字段会提交给后端；电话/邮箱传空串可清空。
     */
    suspend fun updateProfile(
        nickName: String? = null,
        phone: String? = null,
        email: String? = null
    ) {
        apiCall(tokenStore) {
            api.updateProfile(
                UpdateProfileRequest(
                    nickName = nickName,
                    phone = phone,
                    email = email
                )
            )
        }
        // 同步本地缓存，返回「我的」页时无需等网络刷新也能看到
        if (nickName != null) tokenStore.nickName = nickName
        if (phone != null) tokenStore.phone = phone.ifBlank { null }
        if (email != null) tokenStore.email = email.ifBlank { null }
    }

    /**
     * 上传头像。后端会把图片存入 MinIO 并更新 users.avatar_url，
     * 返回可访问的完整 URL，并同步写入本地缓存，供「我的」页立即展示。
     */
    suspend fun uploadAvatar(bytes: ByteArray, fileName: String = "avatar.jpg"): String {
        val part = MultipartBody.Part.createFormData(
            "file",
            fileName,
            bytes.toRequestBody("image/*".toMediaTypeOrNull())
        )
        val result = apiCall(tokenStore) { api.uploadAvatar(part) }
        val url = result["url"].orEmpty()
        // 上传成功即落本地，避免仅依赖后续 refreshProfile
        if (url.isNotBlank()) {
            tokenStore.avatarUrl = url
        }
        return url
    }
}