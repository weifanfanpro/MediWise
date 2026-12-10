package com.mediwise.data.local

import android.content.Context
import org.json.JSONObject

/**
 * 中国省市区三级数据（assets/china_pca.json）。
 * 结构：{ "省": { "市": ["区", ...] } }
 */
object ChinaRegionData {

    data class Selection(
        val province: String,
        val city: String,
        val district: String
    ) {
        /** 展示/落库文案：直辖市省略「市辖区」 */
        fun display(): String = when {
            city == "市辖区" || city == "县" -> "$province$district"
            else -> "$province$city$district"
        }
    }

    @Volatile
    private var tree: Map<String, Map<String, List<String>>>? = null

    fun ensureLoaded(context: Context) {
        if (tree != null) return
        synchronized(this) {
            if (tree != null) return
            tree = load(context.applicationContext)
        }
    }

    fun provinces(context: Context): List<String> {
        ensureLoaded(context)
        return tree?.keys?.toList().orEmpty()
    }

    fun cities(context: Context, province: String): List<String> {
        ensureLoaded(context)
        return tree?.get(province)?.keys?.toList().orEmpty()
    }

    fun districts(context: Context, province: String, city: String): List<String> {
        ensureLoaded(context)
        return tree?.get(province)?.get(city).orEmpty()
    }

    /**
     * 把已有 region 文本尽量解析回三级选中项，便于编辑回显。
     */
    fun parse(context: Context, region: String): Selection? {
        ensureLoaded(context)
        val raw = region.trim()
        if (raw.isEmpty()) return null
        val provinces = tree ?: return null
        val province = provinces.keys.firstOrNull { raw.startsWith(it) } ?: return null
        val rest = raw.removePrefix(province)
        val cityMap = provinces[province] ?: return null
        // 先匹配真实市名；直辖市常见「省+区」无市名
        val city = cityMap.keys
            .sortedByDescending { it.length }
            .firstOrNull { rest.startsWith(it) }
            ?: cityMap.keys.firstOrNull { it == "市辖区" || it == "县" }
            ?: cityMap.keys.firstOrNull()
            ?: return null
        val afterCity = if (rest.startsWith(city)) rest.removePrefix(city) else rest
        val districts = cityMap[city].orEmpty()
        val district = districts
            .sortedByDescending { it.length }
            .firstOrNull { afterCity.startsWith(it) || afterCity == it }
            ?: districts.firstOrNull()
            ?: return null
        return Selection(province, city, district)
    }

    private fun load(context: Context): Map<String, Map<String, List<String>>> {
        val text = context.assets.open("china_pca.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val result = LinkedHashMap<String, Map<String, List<String>>>()
        val provinceKeys = root.keys()
        while (provinceKeys.hasNext()) {
            val province = provinceKeys.next()
            val cityObj = root.getJSONObject(province)
            val cities = LinkedHashMap<String, List<String>>()
            val cityKeys = cityObj.keys()
            while (cityKeys.hasNext()) {
                val city = cityKeys.next()
                val arr = cityObj.getJSONArray(city)
                val districts = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    districts.add(arr.getString(i))
                }
                cities[city] = districts
            }
            result[province] = cities
        }
        return result
    }
}
