package com.mediwise.ui.screen.main

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mediwise.MediWiseApplication
import com.mediwise.data.model.MedicineRecipient
import com.mediwise.ui.animation.CircularRevealHost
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
import kotlinx.coroutines.delay

/** 底部 Tab 项：选中/未选中使用不同图标。 */
private data class TabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val tabs = listOf(
    TabItem("首页", Icons.Filled.Home, Icons.Outlined.Home),
    TabItem("扫药", Icons.Filled.QrCodeScanner, Icons.Outlined.QrCodeScanner),
    TabItem("咨询", Icons.Filled.Chat, Icons.Outlined.Chat),
    TabItem("我的", Icons.Filled.Person, Icons.Outlined.Person)
)

/** 咨询 Tab 在底栏中的索引（仅用于定位圆心，不再作为 selected 页）。 */
private const val TAB_CHAT = 2

/**
 * 主框架：底部四 Tab。
 * 点「咨询」时以按钮为圆心圆形水波扩散铺满，收起时同样收回圆心。
 */
@Composable
fun MainScreen(
    onLoggedOut: () -> Unit,
    onOpenMedicineList: (MedicineRecipient?) -> Unit,
    onOpenHistory: (MedicineRecipient?) -> Unit,
    onOpenMissedStats: (MedicineRecipient?) -> Unit,
    onOpenPoints: () -> Unit,
    onOpenMall: () -> Unit,
    onOpenAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFamily: () -> Unit,
    onOpenPharmacy: () -> Unit,
    onOpenStock: (MedicineRecipient?) -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenManualAdd: () -> Unit,
    onOpenScanResult: (Long) -> Unit,
    scanViewModel: ScanViewModel
) {
    // 底栏主内容 Tab：0 首页 / 1 扫药 / 3 我的（咨询是浮层，不占 selected）
    var selected by rememberSaveable { mutableIntStateOf(0) }
    // 兼容旧版把 selected 存成 2（咨询）的情况
    val contentTab = when (selected) {
        1 -> 1
        3 -> 3
        else -> 0
    }
    var chatOpen by rememberSaveable { mutableStateOf(false) }
    // 完全展开后隐藏底栏，给输入区让位；收起动画一开始就恢复底栏
    var chatSettledOpen by rememberSaveable { mutableStateOf(false) }
    var revealOrigin by remember { mutableStateOf(Offset.Zero) }
    var chatTabCenter by remember { mutableStateOf(Offset.Zero) }
    // 首页落稳后再预热咨询页，点击时不再首次拼装整页
    var chatPrewarm by remember { mutableStateOf(false) }

    val container = MediWiseApplication.instance.container

    LaunchedEffect(Unit) {
        delay(700)
        chatPrewarm = true
    }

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
                    container.familyRepository
                )
            }
        }
    )
    val chatViewModel: ChatViewModel = viewModel(
        key = "chat",
        factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    container.apiService,
                    container.chatPinStore,
                    container.chatStreamClient,
                    container.chatCacheStore,
                    onRemindersChanged = {
                        container.reminderNotifier.syncAll(container.medicineHub.reminders)
                    }
                )
            }
        }
    )

    fun openChat() {
        if (chatTabCenter != Offset.Zero) {
            revealOrigin = chatTabCenter
        }
        chatOpen = true
    }

    fun closeChat() {
        chatSettledOpen = false
        chatOpen = false
    }

    // 展开落稳后再吃返回，避免切换瞬间误触
    var chatBackEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(chatSettledOpen) {
        if (chatSettledOpen) {
            chatBackEnabled = false
            delay(200)
            chatBackEnabled = true
        } else {
            chatBackEnabled = false
        }
    }

    BackHandler(enabled = chatBackEnabled || chatOpen) {
        closeChat()
    }

    // 非首页 Tab 先退回首页；仅在首页时按返回才退出应用
    BackHandler(enabled = !chatOpen && selected != 0) {
        selected = 0
    }

    val hideBottomBar = chatSettledOpen

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = AppBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!hideBottomBar) {
                    NavigationBar(
                        containerColor = Color.White,
                        contentColor = Brand,
                        tonalElevation = 0.dp,
                        windowInsets = NavigationBarDefaults.windowInsets
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = if (index == TAB_CHAT) {
                                chatOpen
                            } else {
                                !chatOpen && selected == index
                            }
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    if (index == TAB_CHAT) {
                                        if (!chatOpen) openChat()
                                    } else {
                                        if (chatOpen) closeChat()
                                        selected = index
                                    }
                                },
                                modifier = if (index == TAB_CHAT) {
                                    Modifier.onGloballyPositioned { coords ->
                                        val pos = coords.positionInRoot()
                                        chatTabCenter = Offset(
                                            pos.x + coords.size.width / 2f,
                                            pos.y + coords.size.height / 2f
                                        )
                                    }
                                } else {
                                    Modifier
                                },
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
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (hideBottomBar) 0.dp else innerPadding.calculateBottomPadding())
            ) {
                // 底页保持进入咨询前的 Tab，扩散层盖在上面
                when (contentTab) {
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
                    else -> MineScreen(
                        viewModel = mineViewModel,
                        onLoggedOut = onLoggedOut,
                        onOpenMedicineList = onOpenMedicineList,
                        onOpenHistory = onOpenHistory,
                        onOpenMissedStats = onOpenMissedStats,
                        onOpenPoints = onOpenPoints,
                        onOpenMall = onOpenMall,
                        onOpenAddress = onOpenAddress,
                        onOpenAbout = onOpenAbout,
                        onOpenProfile = onOpenProfile,
                        onOpenFamily = onOpenFamily,
                        onOpenPharmacy = onOpenPharmacy,
                        onOpenStock = onOpenStock,
                        onOpenFeedback = onOpenFeedback
                    )
                }
            }
        }

        CircularRevealHost(
            visible = chatOpen,
            origin = revealOrigin,
            prewarm = chatPrewarm,
            onSettled = { fullyShown ->
                chatSettledOpen = fullyShown
            }
        ) {
            ChatScreen(
                viewModel = chatViewModel,
                onLoggedOut = onLoggedOut,
                onClose = { closeChat() }
            )
        }
    }
}
