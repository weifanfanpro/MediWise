package com.mediwise.ui.screen.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.mediwise.ui.theme.TextTertiary

private data class TabItem(
    val label: String,
    val icon: ImageVector
)

private val tabs = listOf(
    TabItem("首页", Icons.Default.Home),
    TabItem("扫药", Icons.Default.Search),
    TabItem("咨询", Icons.Default.Email),
    TabItem("我的", Icons.Default.Person)
)

/**
 * 主框架：底部四 Tab（首页 / 扫药 / 咨询 / 我的）。
 * 对应小程序 pages/tab-shell + custom-tab-bar。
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
    scanViewModel: ScanViewModel
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val container = MediWiseApplication.instance.container

    val homeViewModel: HomeViewModel = viewModel(
        key = "home",
        factory = viewModelFactory {
            initializer { HomeViewModel(container.homeRepository) }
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
        bottomBar = {
            NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Brand,
                            selectedTextColor = Brand,
                            indicatorColor = Brand.copy(alpha = 0.10f),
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
                .padding(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding()
                )
        ) {
            when (selected) {
                0 -> HomeScreen(
                    viewModel = homeViewModel,
                    onLoggedOut = onLoggedOut
                )
                1 -> ScanScreen(
                    viewModel = scanViewModel,
                    onOpenLibrary = onOpenLibrary,
                    onOpenCamera = onOpenCamera,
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
