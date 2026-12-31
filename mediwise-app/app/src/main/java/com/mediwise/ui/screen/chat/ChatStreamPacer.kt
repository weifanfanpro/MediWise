package com.mediwise.ui.screen.chat

/**
 * 打字机节流缓冲：网络 SSE 增量先入队（非阻塞、不丢帧），UI 按固定节奏匀速取字展示。
 * 正常节奏偏慢保证可读性；上游结束后加速排空尾量，不让用户久等。
 */
internal class ChatStreamPacer(
    private val baseBatchChars: Int = BASE_BATCH_CHARS,
    val tickMillis: Long = TICK_MILLIS
) {
    private val lock = Any()
    private val reasoning = StringBuilder()
    private val content = StringBuilder()
    private var closed = false

    fun offerReasoning(text: String) {
        if (text.isEmpty()) return
        synchronized(lock) {
            if (!closed) reasoning.append(text)
        }
    }

    fun offerContent(text: String) {
        if (text.isEmpty()) return
        synchronized(lock) {
            if (!closed) content.append(text)
        }
    }

    fun close() {
        synchronized(lock) { closed = true }
    }

    /** 关闭并立即取空剩余缓冲（用于错误/鉴权失败收尾，先停展示协程再调用）。 */
    fun closeAndDrain(): Pair<String, String> = synchronized(lock) {
        closed = true
        val r = reasoning.toString()
        val c = content.toString()
        reasoning.setLength(0)
        content.setLength(0)
        r to c
    }

    /** 取下一批展示文本（思考片段优先）；上游已关闭且缓冲为空时返回 null。 */
    fun nextBatch(): Pair<String, String>? = synchronized(lock) {
        if (reasoning.isEmpty() && content.isEmpty()) {
            return if (closed) null else ("" to "")
        }
        val backlog = reasoning.length + content.length
        val target = when {
            closed -> (backlog / 5).coerceAtLeast(baseBatchChars * 2)
            backlog > 200 -> baseBatchChars * 4
            backlog > 80 -> baseBatchChars * 2
            else -> baseBatchChars
        }
        if (reasoning.isNotEmpty()) {
            takeHead(reasoning, target) to ""
        } else {
            "" to takeHead(content, target)
        }
    }

    private fun takeHead(buf: StringBuilder, count: Int): String {
        var end = count.coerceAtMost(buf.length)
        if (end in 1 until buf.length && Character.isHighSurrogate(buf[end - 1])) end++
        val out = buf.substring(0, end)
        buf.delete(0, end)
        return out
    }

    companion object {
        const val BASE_BATCH_CHARS = 3
        const val TICK_MILLIS = 65L
    }
}
