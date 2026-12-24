package com.mediwise.data.remote

import com.google.gson.annotations.SerializedName

/**
 * 后端统一响应结构：{ "code": 0, "message": "ok", "data": ... }
 * code == 0 表示成功。
 */
data class ApiResponse<T>(
    @SerializedName("code") val code: Int = -1,
    @SerializedName("message") val message: String? = null,
    @SerializedName("data") val data: T? = null
) {
    val isSuccess: Boolean get() = code == 0
}

/** 业务异常：message 仅作为候选提示，展示前仍需经过 [resolveErrorMessage] 清洗。 */
class ApiException(
    val code: Int,
    override val message: String
) : Exception(message)

private val fallbackMessages: Map<Int, String> = mapOf(
    401 to ErrorMessageConstants.UNAUTHORIZED,
    1001 to ErrorMessageConstants.UNAUTHORIZED,
    1002 to ErrorMessageConstants.UNAUTHORIZED,
    2001 to ErrorMessageConstants.PARAM_CHECK_FAILED,
    3001 to ErrorMessageConstants.OPERATION_FAILED,
    500 to ErrorMessageConstants.SERVER_BUSY
)

/**
 * 把业务码与后端原始提示转成安全可展示的文案：业务中文提示优先，技术细节或默认值走兜底。
 */
internal fun resolveErrorMessage(code: Int, message: String?): String =
    message.toSafeErrorMessage(fallbackMessages[code] ?: ErrorMessageConstants.OPERATION_FAILED)
