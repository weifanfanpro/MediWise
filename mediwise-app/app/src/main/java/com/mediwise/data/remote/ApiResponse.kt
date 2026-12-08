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

/** 业务异常：把后端返回的 message 透传到 UI。 */
class ApiException(
    val code: Int,
    override val message: String
) : Exception(message)

/**
 * 业务码到用户可读文案的兜底映射。
 *
 * 后端已经返回了中文提示时优先用后端的；只有拿到裸码或文案缺失（例如网关拦截、
 * 老版本后端）时才用这里的兜底，避免用户看到「业务异常」这类无意义提示。
 */
private val fallbackMessages: Map<Int, String> = mapOf(
    1001 to "登录已过期，请重新登录",
    1002 to "登录已过期，请重新登录",
    2001 to "请检查填写内容是否正确",
    3001 to "操作失败，请稍后重试",
    500 to "服务繁忙，请稍后重试"
)

/**
 * 把业务码转成可直接展示的文案。
 *
 * @param code 后端业务码
 * @param message 后端原始提示，可能为空或为默认值
 * @return 优先使用有意义的原始提示，否则回落到兜底文案
 */
internal fun resolveErrorMessage(code: Int, message: String?): String {
    val trimmed = message?.trim().orEmpty()
    val meaningful = trimmed.isNotEmpty() && trimmed != "ok" && trimmed != "null"
    return if (meaningful) trimmed else fallbackMessages[code] ?: "操作失败，请重试"
}
