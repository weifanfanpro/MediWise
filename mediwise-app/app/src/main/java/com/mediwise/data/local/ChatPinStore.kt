package com.mediwise.data.local

import android.content.Context

/**
 * 咨询会话置顶（本地偏好）。
 * 未改库加字段前先落本地，避免 DDL；后续若上云同步可迁到后端 pinned 字段。
 */
class ChatPinStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getPinnedIds(): Set<Long> =
        prefs.getStringSet(KEY_IDS, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun setPinnedIds(ids: Set<Long>) {
        prefs.edit()
            .putStringSet(KEY_IDS, ids.map { it.toString() }.toSet())
            .apply()
    }

    fun pin(ids: Collection<Long>) {
        setPinnedIds(getPinnedIds() + ids)
    }

    fun unpin(ids: Collection<Long>) {
        setPinnedIds(getPinnedIds() - ids.toSet())
    }

    companion object {
        private const val PREFS = "mediwise_chat_pins"
        private const val KEY_IDS = "pinned_session_ids"
    }
}
