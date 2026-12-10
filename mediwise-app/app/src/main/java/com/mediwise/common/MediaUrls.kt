package com.mediwise.common

import android.net.Uri
import com.mediwise.BuildConfig

/**
 * 媒体地址解析：把 MinIO 直链改写到后端同源代理。
 *
 * 联调时 API 走 `127.0.0.1:8080` + adb reverse，手机通常访问不到 MinIO `:9000`，
 * Coil 直连封面会静默失败；统一改成 `/api/app/media/{bucket}/{object}`。
 */
object MediaUrls {

    /**
     * @return 可供 Coil / 浏览器加载的绝对 URL；空串返回 null
     */
    fun resolve(raw: String?): String? {
        val src = raw?.trim().orEmpty()
        if (src.isEmpty()) return null

        val apiBase = BuildConfig.API_BASE_URL.trimEnd('/')
        val uri = runCatching { Uri.parse(src) }.getOrNull()
        if (uri?.scheme?.startsWith("http") == true) {
            val path = uri.encodedPath?.trimStart('/')?.takeIf { it.isNotEmpty() } ?: return src
            // 已是本机 API 代理，避免重复改写
            if (src.contains("/api/app/media/")) return src
            // MinIO 默认 9000，或路径以业务桶 mediwise-* 开头
            val looksLikeMinio = uri.port == 9000 || path.startsWith("mediwise-")
            if (looksLikeMinio) {
                return "$apiBase/api/app/media/$path"
            }
            return src
        }

        // 相对路径：补上 API 根
        return "$apiBase/${src.trimStart('/')}"
    }
}
