package com.mediwise.data.remote

/**
 * 用户可读错误文案清洗。
 *
 * 后端业务提示、网络层提示只有是简短中文且无技术特征时才允许直接展示；
 * 其余异常（堆栈、SQL、HTTP 码、IP/URL、类名、英文 SDK 报错）一律回落到场景兜底文案。
 */

private val technicalKeywords = listOf(
    "exception", "throwable", "stacktrace", "sql", "jdbc", "mybatis",
    "http://", "https://", "localhost", "adb reverse", "local.properties",
    "api key", "api_key", "apikey", "token", "java.", "javax.", "android.", "kotlin.",
    "springframework", "failed to", "connection reset", "connection refused",
    "timed out", "timeout", "socket", "econn", "expected ", "json", "malformed",
    "internal server error", "bad gateway", "重启后端", "服务未更新"
)

private val meaninglessDefaults = setOf("ok", "null", "业务异常", "参数错误", "系统错误", "请求失败")
private val ipRegex = Regex("""\b\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}(:\d+)?\b""")
private val longEnglishTokenRegex = Regex("""[A-Za-z]{5,}""")

/** 是否是可以直接展示给用户的友好短提示。 */
fun String?.isSafeUserMessage(): Boolean {
    if (this.isNullOrBlank()) return false
    val text = trim()
    if (text.length > 60 || text.contains('\n') || text.contains('\r')) return false
    if (text.contains('{') || text.contains('}') || text.contains('"')) return false
    if (text.lowercase() in meaninglessDefaults) return false
    // 必须包含中文；纯英文/裸数字/错误码一律不直接展示
    if (text.none { it in '一'..'龥' }) return false
    val lower = text.lowercase()
    if (technicalKeywords.any { it in lower }) return false
    if (ipRegex.containsMatchIn(text) || longEnglishTokenRegex.containsMatchIn(text)) return false
    return true
}

/** 清洗后端或流式接口返回的文案，不安全时返回场景兜底。 */
fun String?.toSafeErrorMessage(fallback: String = ErrorMessageConstants.OPERATION_FAILED): String =
    if (isSafeUserMessage()) this!!.trim() else fallback

/** 把任意异常转成面向用户的提示；未知异常绝不透传原始 message。 */
fun Throwable.toUserMessage(fallback: String = ErrorMessageConstants.OPERATION_FAILED): String = when (this) {
    is UnauthorizedException -> ErrorMessageConstants.UNAUTHORIZED
    is ApiException -> resolveErrorMessage(code, message)
    is NetworkException -> message.toSafeErrorMessage(ErrorMessageConstants.NETWORK_EXCEPTION)
    is IllegalArgumentException, is IllegalStateException ->
        message.toSafeErrorMessage(fallback)
    else -> fallback
}

/** HTTP 状态码对应的用户可读提示。 */
fun httpErrorMessage(code: Int): String = when (code) {
    400 -> ErrorMessageConstants.HTTP_BAD_REQUEST
    401 -> ErrorMessageConstants.UNAUTHORIZED
    403 -> ErrorMessageConstants.HTTP_FORBIDDEN
    404 -> ErrorMessageConstants.HTTP_NOT_FOUND
    408 -> ErrorMessageConstants.NETWORK_TIMEOUT
    409 -> ErrorMessageConstants.HTTP_CONFLICT
    413 -> ErrorMessageConstants.HTTP_PAYLOAD_TOO_LARGE
    429 -> ErrorMessageConstants.HTTP_TOO_MANY_REQUESTS
    in 500..599 -> ErrorMessageConstants.SERVER_BUSY
    else -> ErrorMessageConstants.HTTP_REQUEST_FAILED
}
