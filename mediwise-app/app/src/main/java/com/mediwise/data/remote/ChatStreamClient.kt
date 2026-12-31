package com.mediwise.data.remote

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.mediwise.BuildConfig
import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.AiChatSendRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** 解析后的 DeepSeek 协议流式事件。 */
sealed interface ChatStreamEvent {
    data class Ready(val sessionId: Long?) : ChatStreamEvent
    data class ThinkDelta(val text: String) : ChatStreamEvent
    data class ContentDelta(val text: String) : ChatStreamEvent
    data class Title(val title: String) : ChatStreamEvent
    data class Error(val message: String) : ChatStreamEvent
    data object Unauthorized : ChatStreamEvent
    data object Finished : ChatStreamEvent

    /** 工作流：药品小卡片（药品咨询板块下发） */
    data class DrugCard(val card: DrugCardData) : ChatStreamEvent

    /** 工作流：引导选项（健康知识板块下发，点选后作为用户消息回流） */
    data class QuickReply(val question: String?, val options: List<QuickReplyOption>) : ChatStreamEvent

    /** 工作流：AI 提醒创建/修改/删除已落库，客户端需立即与服务器对账本地系统闹钟 */
    data object ReminderChanged : ChatStreamEvent
}

/** 药品小卡片数据（对齐后端 drug_card 事件）。 */
data class DrugCardData(
    val name: String? = null,
    val tradeName: String? = null,
    val genericName: String? = null,
    val section: String? = null,
    val summary: String? = null,
    val detail: String? = null,
    val score: Double? = null,
    val libraryId: String? = null,
    val docId: String? = null,
    val imageUrl: String? = null
)

/** 引导选项（对齐后端 quick_reply 事件）。 */
data class QuickReplyOption(
    val label: String? = null,
    val value: String? = null
)

/**
 * SSE 流式聊天客户端：解析 DeepSeek 协议格式（ready / fragments / APPEND / 简写 v / title / close）。
 * 取消协程即刻中断底层 OkHttp Call，实现「停止生成」。
 */
class ChatStreamClient(private val tokenStore: TokenStore) {

    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .addInterceptor(AuthInterceptor(tokenStore))
        .connectTimeout(15, TimeUnit.SECONDS)
        // SSE 流式读取不设短读超时，避免深度思考长时间无字节时误断
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun stream(requestBody: AiChatSendRequest): Flow<ChatStreamEvent> = callbackFlow {
        val url = BuildConfig.API_BASE_URL.trimEnd('/') + "/api/app/ai-chat/send-stream"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .post(gson.toJson(requestBody).toRequestBody(jsonMediaType))
            .build()

        val call = client.newCall(req)

        val job = launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (response.code == 401) {
                        tokenStore.clearSession()
                        trySend(ChatStreamEvent.Unauthorized)
                        close()
                        return@use
                    }
                    if (!response.isSuccessful) {
                        trySend(ChatStreamEvent.Error(httpErrorMessage(response.code)))
                        close()
                        return@use
                    }

                    val body = response.body ?: run {
                        trySend(ChatStreamEvent.Error(ErrorMessageConstants.SERVER_BUSY))
                        close()
                        return@use
                    }

                    // 追踪当前活跃片段类型，用于处理简写 {"v":"..."} 增量
                    var currentFragmentType = "RESPONSE"
                    var currentEventName: String? = null
                    var finishedEmitted = false
                    val dataLines = StringBuilder()

                    fun flushEvent() {
                        if (dataLines.isEmpty()) {
                            currentEventName = null
                            return
                        }
                        val rawData = dataLines.toString().trim()
                        dataLines.clear()
                        val evName = currentEventName
                        currentEventName = null

                        if (rawData.isEmpty()) return
                        val obj = runCatching { gson.fromJson(rawData, JsonObject::class.java) }.getOrNull()
                            ?: return

                        when (evName) {
                            "ready" -> {
                                val sid = obj.get("session_id")?.takeIf { !it.isJsonNull }?.asLong
                                trySend(ChatStreamEvent.Ready(sid))
                            }
                            "title" -> {
                                val t = obj.get("content")?.takeIf { !it.isJsonNull }?.asString
                                if (!t.isNullOrBlank()) trySend(ChatStreamEvent.Title(t))
                            }
                            "error" -> {
                                val raw = obj.get("message")?.takeIf { !it.isJsonNull }?.asString
                                trySend(ChatStreamEvent.Error(raw.toSafeErrorMessage(ErrorMessageConstants.CHAT_REPLY_FAILED)))
                            }
                            "close" -> {
                                if (!finishedEmitted) {
                                    finishedEmitted = true
                                    trySend(ChatStreamEvent.Finished)
                                }
                            }
                            "update_session", "update_chat_status" -> Unit
                            "drug_card" -> {
                                val cardEl = obj.get("card")?.takeIf { it.isJsonObject } ?: obj
                                val card = runCatching {
                                    gson.fromJson(cardEl, DrugCardData::class.java)
                                }.getOrNull()
                                if (card != null) trySend(ChatStreamEvent.DrugCard(card))
                            }
                            "quick_reply" -> {
                                val question = obj.get("question")?.takeIf { !it.isJsonNull }?.asString
                                val options = obj.getAsJsonArray("options")?.mapNotNull { el ->
                                    runCatching { gson.fromJson(el, QuickReplyOption::class.java) }.getOrNull()
                                }.orEmpty()
                                trySend(ChatStreamEvent.QuickReply(question, options))
                            }
                            "reminder_changed" -> {
                                trySend(ChatStreamEvent.ReminderChanged)
                            }
                            else -> {
                                // 无名 data 事件：DeepSeek 增量协议
                                currentFragmentType = handlePatchEvent(obj, currentFragmentType) { ev ->
                                    trySend(ev)
                                }
                            }
                        }
                    }

                    BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            when {
                                line.isEmpty() -> flushEvent()
                                line.startsWith("event:") -> {
                                    currentEventName = line.substring(6).trim()
                                }
                                line.startsWith("data:") -> {
                                    if (dataLines.isNotEmpty()) dataLines.append('\n')
                                    dataLines.append(line.substring(5).trimStart())
                                }
                            }
                        }
                        flushEvent()
                    }
                    if (!finishedEmitted) {
                        finishedEmitted = true
                        trySend(ChatStreamEvent.Finished)
                    }
                }
            } catch (e: IOException) {
                // 主动 cancel 时不报错误
                if (!call.isCanceled()) {
                    trySend(ChatStreamEvent.Error(ErrorMessageConstants.NETWORK_INTERRUPTED))
                }
            } catch (e: Exception) {
                if (!call.isCanceled()) {
                    trySend(ChatStreamEvent.Error(ErrorMessageConstants.AI_STREAM_INTERRUPTED))
                }
            } finally {
                close()
            }
        }

        awaitClose {
            call.cancel()
            job.cancel()
        }
    }

    /**
     * 解析 DeepSeek 增量补丁，返回更新后的当前片段类型（THINK / RESPONSE）。
     */
    private fun handlePatchEvent(
        obj: JsonObject,
        currentType: String,
        emit: (ChatStreamEvent) -> Unit
    ): String {
        val path = obj.get("p")?.takeIf { !it.isJsonNull }?.asString
        val op = obj.get("o")?.takeIf { !it.isJsonNull }?.asString
        val explicitType = obj.get("t")?.takeIf { !it.isJsonNull }?.asString
        val v: JsonElement = obj.get("v") ?: return currentType

        // 1. 文本增量：优先按帧内自描述 t 字段判断归属（不依赖跨帧状态），未带 t 时兼容旧帧 currentType；
        //    显式拒绝把 SET 覆盖帧当成追加导致文本重复。
        if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
            if (path == null || path == "response/fragments/-1/content") {
                if (op != null && op != "APPEND") {
                    return explicitType ?: currentType
                }
                val delta = v.asString
                if (delta.isNotEmpty()) {
                    val effectiveType = explicitType ?: currentType
                    if (effectiveType == "THINK") {
                        emit(ChatStreamEvent.ThinkDelta(delta))
                    } else {
                        emit(ChatStreamEvent.ContentDelta(delta))
                    }
                }
            }
            return explicitType ?: currentType
        }

        // 2. 初始完整 response：{"v":{"response":{"fragments":[...]}}}
        if (path == null && v.isJsonObject) {
            val resp = v.asJsonObject.getAsJsonObject("response") ?: return currentType
            val frags = resp.getAsJsonArray("fragments") ?: return currentType
            var lastType = currentType
            for (el in frags) {
                if (!el.isJsonObject) continue
                val f = el.asJsonObject
                val type = f.get("type")?.takeIf { !it.isJsonNull }?.asString ?: "RESPONSE"
                val text = f.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                lastType = type
                if (text.isNotEmpty()) {
                    if (type == "THINK") emit(ChatStreamEvent.ThinkDelta(text))
                    else emit(ChatStreamEvent.ContentDelta(text))
                }
            }
            return lastType
        }

        // 3. 追加新片段：{"p":"response/fragments","o":"APPEND","v":[{"type":"RESPONSE","content":"..."}]}
        if (path == "response/fragments" && v.isJsonArray) {
            var lastType = currentType
            for (el in v.asJsonArray) {
                if (!el.isJsonObject) continue
                val f = el.asJsonObject
                val type = f.get("type")?.takeIf { !it.isJsonNull }?.asString ?: "RESPONSE"
                val text = f.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                lastType = type
                if (text.isNotEmpty()) {
                    if (type == "THINK") emit(ChatStreamEvent.ThinkDelta(text))
                    else emit(ChatStreamEvent.ContentDelta(text))
                }
            }
            return lastType
        }

        return currentType
    }
}
