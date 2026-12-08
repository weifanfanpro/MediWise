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

    suspend fun updateNickName(nickName: String) {
        apiCall(tokenStore) { api.updateProfile(UpdateProfileRequest(nickName = nickName)) }
    }

    /**
     * 上传头像。后端会把图片存入 MinIO 并更新 users.avatar_url，
     * 返回可访问的完整 URL。
     */
    suspend fun uploadAvatar(bytes: ByteArray, fileName: String = "avatar.jpg"): String {
        val part = MultipartBody.Part.createFormData(
            "file",
            fileName,
            bytes.toRequestBody("image/*".toMediaTypeOrNull())
        )
        val result = apiCall(tokenStore) { api.uploadAvatar(part) }
        return result["url"].orEmpty()
    }
}