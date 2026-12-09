package com.mediwise.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.mediwise.BuildConfig

/**
 * 开发联调：把进程网络绑到 WiFi。
 *
 * 小米等机型的「智能双通道 / WLAN 助理」常把 App 流量绕开局域网，
 * 表现为 shell/curl 能访问电脑 IP，但 App 登录连接超时。
 * 仅 Debug 且 API 指向局域网/本机时生效。
 */
object DevNetworkBinder {

    private const val TAG = "DevNetworkBinder"

    fun bindToWifiIfNeeded(context: Context) {
        if (!BuildConfig.DEBUG) return
        if (!isLanOrLoopbackApi(BuildConfig.API_BASE_URL)) return

        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return

        bindCurrentWifi(cm)

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                cm.bindProcessToNetwork(network)
                Log.i(TAG, "bound process to WiFi network=$network api=${BuildConfig.API_BASE_URL}")
            }

            override fun onLost(network: Network) {
                if (cm.boundNetworkForProcess == network) {
                    cm.bindProcessToNetwork(null)
                    Log.i(TAG, "cleared WiFi process bind after loss")
                }
            }
        })
    }

    private fun bindCurrentWifi(cm: ConnectivityManager) {
        val wifi = cm.allNetworks.firstOrNull { network ->
            cm.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (wifi != null) {
            cm.bindProcessToNetwork(wifi)
            Log.i(TAG, "initial bind to WiFi network=$wifi api=${BuildConfig.API_BASE_URL}")
        } else {
            Log.w(TAG, "no WiFi network to bind; api=${BuildConfig.API_BASE_URL}")
        }
    }

    private fun isLanOrLoopbackApi(url: String): Boolean {
        val host = url.substringAfter("://").substringBefore("/").substringBefore(":")
        return host == "127.0.0.1" ||
            host == "localhost" ||
            host.startsWith("192.168.") ||
            host.startsWith("10.") ||
            host.startsWith("172.")
    }
}
