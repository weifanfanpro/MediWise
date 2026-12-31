package com.mediwise

import com.mediwise.ui.screen.chat.ChatStreamPacer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStreamPacerTest {

    @Test
    fun liveStreamRevealsInSmallBatchesAndKeepsOrder() {
        val pacer = ChatStreamPacer(baseBatchChars = 3)
        pacer.offerContent("你好世界，这是流式输出测试。")
        pacer.offerReasoning("思考片段")

        val think = pacer.nextBatch()
        assertEquals("思考片", think?.first)
        assertEquals("", think?.second)

        pacer.close()
        val sb = StringBuilder(think?.first.orEmpty())
        var guard = 0
        while (true) {
            val batch = pacer.nextBatch() ?: break
            sb.append(batch.first).append(batch.second)
            guard++
            assertTrue("close 后应在有限批次内排空", guard < 20)
        }
        assertEquals("思考片段你好世界，这是流式输出测试。", sb.toString())
        assertNull(pacer.nextBatch())
    }

    @Test
    fun closeAndDrainReturnsRemainingAndStopsFurtherOffers() {
        val pacer = ChatStreamPacer(baseBatchChars = 2)
        pacer.offerContent("abcdef")
        assertEquals("" to "ab", pacer.nextBatch())
        val tail = pacer.closeAndDrain()
        assertEquals("" to "cdef", tail)
        pacer.offerContent("late")
        assertNull(pacer.nextBatch())
    }

    @Test
    fun doesNotSplitSurrogatePair() {
        val pacer = ChatStreamPacer(baseBatchChars = 1)
        pacer.offerContent("😀x")
        val first = pacer.nextBatch()
        assertEquals("😀", first?.second)
        val second = pacer.nextBatch()
        assertEquals("x", second?.second)
    }
}
