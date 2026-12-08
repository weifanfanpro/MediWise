package com.mediwise.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * 家庭代看视角。
 *
 * 对应小程序 utils/view.ts：当前查看的是「自己」还是某位家人。
 * 记录被照看人的用户主键，各接口把它作为 targetUserId 传给后端。
 */
class ViewScopeStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 当前查看的账号 id；等于自己时表示本人视角。 */
    private var viewUserId: String? by stringPref(prefs, KEY_VIEW_USER_ID)

    /** 展示用标签，如「我自己」「张三」。 */
    var viewLabel: String? by stringPref(prefs, KEY_VIEW_LABEL)

    /** 当前被查看人 id。 */
    val currentViewUserId: String? get() = viewUserId

    /** 被查看人的账号主键；本人视角返回 null（不传 targetUserId）。 */
    fun targetUserId(selfAccountId: String?): String? {
        val view = viewUserId
        if (view.isNullOrEmpty()) return null
        if (view == selfAccountId) return null
        return view
    }

    fun setView(userId: String, label: String) {
        viewUserId = userId
        viewLabel = label
    }

    fun resetToSelf(selfAccountId: String?) {
        if (selfAccountId.isNullOrEmpty()) {
            clear()
            return
        }
        setView(selfAccountId, "我自己")
    }

    fun isSelfView(selfAccountId: String?): Boolean = targetUserId(selfAccountId) == null

    fun clear() {
        viewUserId = null
        viewLabel = null
    }

    private companion object {
        const val PREFS_NAME = "mediwise_view"
        const val KEY_VIEW_USER_ID = "view_user_id"
        const val KEY_VIEW_LABEL = "view_label"
    }
}

/** SharedPreferences 的 String 属性委托。 */
private fun stringPref(
    prefs: SharedPreferences,
    key: String
): ReadWriteProperty<Any?, String?> = object : ReadWriteProperty<Any?, String?> {
    override fun getValue(thisRef: Any?, property: KProperty<*>): String? =
        prefs.getString(key, null)

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: String?) {
        prefs.edit().apply {
            if (value.isNullOrEmpty()) remove(key) else putString(key, value)
        }.apply()
    }
}
