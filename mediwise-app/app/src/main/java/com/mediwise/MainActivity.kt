package com.mediwise

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mediwise.notification.ReminderScheduler
import com.mediwise.ui.navigation.MediWiseNavHost
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.MediWiseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 状态栏透明，页面背景直接顶到屏幕上沿；内容避让由各页 Header 自行 statusBarsPadding
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT,
                AndroidColor.TRANSPARENT
            )
        )
        setContent {
            MediWiseTheme {
                // 启动即申请通知权限，并同步一次服务端提醒到本地闹钟
                ReminderPermissionEffect()

                // 全屏铺底，不再预留「白顶栏」空隙；底栏仍由各页 NavigationBar 延伸铺色
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppBackground)
                ) {
                    MediWiseNavHost()
                }
            }
        }
    }
}

/**
 * 通知相关的前置动作：
 * 1. Android 13+ 申请 POST_NOTIFICATIONS
 * 2. Android 12+ 引导开启精确闹钟
 * 3. 同步服务端提醒到本地闹钟（登录态下）
 */
@androidx.compose.runtime.Composable
private fun ReminderPermissionEffect() {
    val context = LocalContext.current

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 用户选择后无需额外处理，未授权时提醒只写入日志 */ }

    LaunchedEffect(Unit) {
        // 通知权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ReminderScheduler.hasNotificationPermission(context)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // 精确闹钟权限（Android 12+ 需跳转系统设置授权）
        if (!ReminderScheduler.canScheduleExact(context)) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                )
            }
        }

        // 把服务端已有提醒注册到本地闹钟
        val app = context.applicationContext as? MediWiseApplication
        if (app != null) {
            ReminderScheduler.ensureChannel(context)
            ReminderScheduler.syncFromServer(context, app.container.medicineHub.reminders)
        }
    }
}
