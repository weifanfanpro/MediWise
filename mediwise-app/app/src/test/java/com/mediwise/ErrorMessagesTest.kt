package com.mediwise

import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.toSafeErrorMessage
import com.mediwise.data.remote.toUserMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessagesTest {

    @Test
    fun unknownException_neverExposesRawMessage() {
        val e = RuntimeException("java.lang.NullPointerException at com.mediwise.Foo.bar(Foo.kt:12)")
        assertEquals("保存失败", e.toUserMessage("保存失败"))
    }

    @Test
    fun technicalBackendMessages_fallBackToFriendlyDefault() {
        val sql = ApiException(500, "SQLSyntaxErrorException: Table 'mediwise.user' doesn't exist")
        assertEquals("服务繁忙，请稍后重试", sql.toUserMessage("加载失败"))

        val ip = ApiException(3001, "Failed to connect to 192.168.1.100:8080")
        assertEquals("操作失败，请稍后重试", ip.toUserMessage())

        val defaultMsg = ApiException(3001, "业务异常")
        assertEquals("操作失败，请稍后重试", defaultMsg.toUserMessage())
    }

    @Test
    fun cleanChineseBusinessMessages_arePreserved() {
        assertEquals("积分余额不足，无法兑换", ApiException(3001, "积分余额不足，无法兑换").toUserMessage())
        assertEquals("请检查网络后重试", "请检查网络后重试".toSafeErrorMessage("操作失败"))
    }

    @Test
    fun networkAndLocalValidationMessages_areFilteredCorrectly() {
        val rawNet = NetworkException("连不上服务器（http://192.168.1.5:8080），请执行 adb reverse")
        assertEquals("网络连接异常，请检查网络后重试", rawNet.toUserMessage())

        assertEquals("请至少选择一张图片", IllegalArgumentException("请至少选择一张图片").toUserMessage())
        assertEquals("保存失败", IllegalArgumentException("name must not be null").toUserMessage("保存失败"))
    }

    @Test
    fun sseOrJsonStackMessages_areRejected() {
        assertEquals("回复暂时失败", "Traceback (most recent call last):\n  File ...".toSafeErrorMessage("回复暂时失败"))
        assertEquals("回复暂时失败", "{\"error\":{\"code\":\"invalid_api_key\"}}".toSafeErrorMessage("回复暂时失败"))
    }
}
