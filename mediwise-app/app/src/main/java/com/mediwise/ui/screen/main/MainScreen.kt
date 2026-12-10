package com.mediwise.ui.screen.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mediwise.MediWiseApplication
import com.mediwise.ui.screen.chat.ChatScreen
import com.mediwise.ui.screen.chat.ChatViewModel
import com.mediwise.ui.screen.home.HomeScreen
import com.mediwise.ui.screen.home.HomeViewModel
import com.mediwise.ui.screen.mine.MineScreen
import com.mediwise.ui.screen.mine.MineViewModel
import com.mediwise.ui.screen.scan.ScanScreen
import com.mediwise.ui.screen.scan.ScanViewModel
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextTertiary

/** 底部 Tab 项：选中/未选中使用不同图标。 */
private data class TabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val tabs = listOf(
    TabItem("首页", Icons.Filled.Home, Icons.Outlined.Home),
    TabItem("扫药", Icons.Filled.QrCodeScanner, Icons.Outlined.QrCodeScanner),
    TabItem("依尼", Icons.Filled.Chat, Icons.Outlined.Chat),
    TabItem("我的", Icons.Filled.Person, Icons.Outlined.Person)
)

/**
 * 主框架：底部四 Tab（首页 / 扫药 / 咨询 / 我的）。
 * 底栏使用 Material 3 NavigationBar，选中态品牌色指示条。
 */
@Composable
fun MainScreen(
    onLoggedOut: () -> Unit,
    onOpenMedicineList: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPoints: () -> Unit,
    onOpenMall: () -> Unit,
    onOpenAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFamily: () -> Unit,
    onOpenPharmacy: () -> Unit,
    onOpenStock: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenCamera: () -> Unit,
    /** 扫药页 → 手动录入药品 */
    onOpenManualAdd: () -> Unit,
    /** 扫药识别成功 → 结果页（medicines.id） */
    onOpenScanResult: (Long) -> Unit,
    scanViewModel: ScanViewModel
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val container = MediWiseApplication.instance.container

    val homeViewModel: HomeViewModel = viewModel(
        key = "home",
        factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    container.homeRepository,
                    container.authRepository,
                    container.reminderNotifier
                )
            }
        }
    )
    val mineViewModel: MineViewModel = viewModel(
        key = "mine",
        factory = viewModelFactory {
            initializer {
                MineViewModel(
                    container.authRepository,
                    container.homeRepository,
                    container.familyRepository,
                    container.viewScopeStore
                )
            }
        }
    )
    val chatViewModel: ChatViewModel = viewModel(
        key = "chat",
        factory = viewModelFactory {
            initializer { ChatViewModel(container.apiService) }
        }
    )

    Scaffold(
        containerColor = AppBackground,
        // 顶部已由 Activity statusBarsPadding 处理；底部交给 NavigationBar 延伸铺色
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // windowInsets 默认含 navigationBars：白底延伸到屏幕底，图标文字上移避让手势条
            NavigationBar(
                containerColor = Color.White,
                contentColor = Brand,
                tonalElevation = 0.dp,
                windowInsets = NavigationBarDefaults.windowInsets
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = selected == index
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selected = index },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Brand,
                            selectedTextColor = Brand,
                            indicatorColor = BrandTint,
                            unselectedIconColor = TextTertiary,
                            unselectedTextColor = TextTertiary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            when (selected) {
                0 -> HomeScreen(
                    viewModel = homeViewModel,
                    onLoggedOut = onLoggedOut,
                    onOpenPharmacy = onOpenPharmacy,
                    onOpenScan = { selected = 1 }
                )
                1 -> ScanScreen(
                    viewModel = scanViewModel,
                    onOpenLibrary = onOpenLibrary,
                    onOpenCamera = onOpenCamera,
                    onOpenManualAdd = onOpenManualAdd,
                    onOpenResult = onOpenScanResult,
                    onLoggedOut = onLoggedOut
                )
                2 -> ChatScreen(
                    viewModel = chatViewModel,
                    onLoggedOut = onLoggedOut
                )
                else -> MineScreen(
                    viewModel = mineViewModel,
                    onLoggedOut = onLoggedOut,
                    onOpenMedicineList = onOpenMedicineList,
                    onOpenHistory = onOpenHistory,
                    onOpenPoints = onOpenPoints,
                    onOpenMall = onOpenMall,
                    onOpenAddress = onOpenAddress,
                    onOpenAbout = onOpenAbout,
                    onOpenHelp = onOpenHelp,
                    onOpenProfile = onOpenProfile,
                    onOpenFamily = onOpenFamily,
                    onOpenPharmacy = onOpenPharmacy,
                    onOpenStock = onOpenStock,
                    onOpenFeedback = onOpenFeedback
                )
            }
        }
    }
}
