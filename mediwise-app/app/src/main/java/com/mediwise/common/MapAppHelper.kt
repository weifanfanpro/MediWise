package com.mediwise.common

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import com.mediwise.data.model.Pharmacy
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 第三方地图调起：百度 / 高德。
 * 行为对齐原微信小程序：选地图 App → 已安装则跳转查看地点，未安装则引导下载。
 */
object MapAppHelper {

    const val PKG_BAIDU = "com.baidu.BaiduMap"
    const val PKG_AMAP = "com.autonavi.minimap"

    private const val SRC = "andr.mediwise.app"

    enum class Vendor(val label: String, val packageName: String) {
        BAIDU("百度地图", PKG_BAIDU),
        AMAP("高德地图", PKG_AMAP)
    }

    fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * 在指定地图 App 中查看药店位置。
     * @return true 已成功调起；false 未安装或失败（调用方应引导下载）
     */
    fun openInMap(context: Context, pharmacy: Pharmacy, vendor: Vendor): Boolean {
        val lat = pharmacy.lat
        val lng = pharmacy.lng
        if (lat == null || lng == null) {
            Toast.makeText(context, "该药店暂无坐标", Toast.LENGTH_SHORT).show()
            return true
        }
        if (!isInstalled(context, vendor.packageName)) {
            return false
        }
        val name = pharmacy.name ?: "药店"
        val address = pharmacy.address.orEmpty()
        return try {
            when (vendor) {
                Vendor.BAIDU -> openBaiduMarker(context, lat, lng, name, address)
                Vendor.AMAP -> {
                    // 后端药店坐标来自百度 Place（BD09）→ 高德需 GCJ-02
                    val (gLat, gLng) = bd09ToGcj02(lat, lng)
                    openAmapMarker(context, gLat, gLng, name)
                }
            }
            true
        } catch (_: Exception) {
            Toast.makeText(context, "无法打开${vendor.label}", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** 跳转应用商店下载（优先市场，失败则官网/网页）。 */
    fun openDownload(context: Context, vendor: Vendor) {
        val marketUri = Uri.parse("market://details?id=${vendor.packageName}")
        val webUri = when (vendor) {
            Vendor.BAIDU -> Uri.parse("https://map.baidu.com/zt/client/index/")
            Vendor.AMAP -> Uri.parse("https://mobile.amap.com/")
        }
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, marketUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                Toast.makeText(context, "请自行安装${vendor.label}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openBaiduMarker(
        context: Context,
        lat: Double,
        lng: Double,
        name: String,
        address: String
    ) {
        val title = encode(name)
        val content = encode(address)
        val uri = Uri.parse(
            "baidumap://map/marker?location=$lat,$lng" +
                "&title=$title&content=$content&coord_type=bd09ll&src=$SRC"
        )
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(PKG_BAIDU)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    private fun openAmapMarker(context: Context, lat: Double, lng: Double, name: String) {
        val poiname = encode(name)
        // dev=0 表示传入的是 GCJ-02
        val uri = Uri.parse(
            "androidamap://viewMap?sourceApplication=$SRC" +
                "&poiname=$poiname&lat=$lat&lon=$lng&dev=0"
        )
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(PKG_AMAP)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    /** BD-09 → GCJ-02（药店坐标来自百度 Place API）。 */
    private fun bd09ToGcj02(lat: Double, lng: Double): Pair<Double, Double> {
        val x = lng - 0.0065
        val y = lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * Math.PI * 3000.0 / 180.0)
        val theta = atan2(y, x) - 0.000003 * cos(x * Math.PI * 3000.0 / 180.0)
        return Pair(z * sin(theta), z * cos(theta))
    }

    private fun encode(text: String): String =
        URLEncoder.encode(text, StandardCharsets.UTF_8.name())
}
