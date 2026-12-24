package com.mediwise.ui.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mediwise.MediWiseApplication
import com.mediwise.ui.screen.about.AboutScreen
import com.mediwise.ui.screen.address.AddressEditScreen
import com.mediwise.ui.screen.address.AddressEditViewModel
import com.mediwise.ui.screen.address.AddressListScreen
import com.mediwise.ui.screen.address.AddressListViewModel
import com.mediwise.ui.screen.camera.CameraCaptureScreen
import com.mediwise.ui.screen.scan.MAX_SCAN_IMAGES
import com.mediwise.ui.screen.family.FamilyScreen
import com.mediwise.ui.screen.family.FamilyViewModel
import com.mediwise.ui.screen.feedback.FeedbackScreen
import com.mediwise.ui.screen.feedback.FeedbackViewModel
import com.mediwise.ui.screen.history.HistoryScreen
import com.mediwise.ui.screen.history.HistoryViewModel
import com.mediwise.ui.screen.library.LibraryDetailScreen
import com.mediwise.ui.screen.library.LibraryDetailViewModel
import com.mediwise.ui.screen.library.LibraryScreen
import com.mediwise.ui.screen.library.LibraryViewModel
import com.mediwise.ui.screen.login.LoginScreen
import com.mediwise.ui.screen.login.LoginViewModel
import com.mediwise.ui.screen.main.MainScreen
import com.mediwise.ui.screen.mall.MallScreen
import com.mediwise.ui.screen.mall.MallViewModel
import com.mediwise.ui.screen.medicine.AddMedicineScreen
import com.mediwise.ui.screen.medicine.AddMedicineViewModel
import com.mediwise.ui.screen.medicine.MedicineDetailScreen
import com.mediwise.ui.screen.medicine.MedicineDetailViewModel
import com.mediwise.ui.screen.medicine.MedicineListScreen
import com.mediwise.ui.screen.medicine.MedicineListViewModel
import com.mediwise.ui.screen.pharmacy.PharmacyScreen
import com.mediwise.ui.screen.pharmacy.PharmacyViewModel
import com.mediwise.ui.screen.points.PointsScreen
import com.mediwise.ui.screen.points.PointsViewModel
import com.mediwise.ui.screen.profile.ProfileEditScreen
import com.mediwise.ui.screen.profile.ProfileEditViewModel
import com.mediwise.ui.screen.reminder.ReminderSettingScreen
import com.mediwise.ui.screen.reminder.ReminderSettingViewModel
import com.mediwise.ui.screen.scan.ScanResultScreen
import com.mediwise.ui.screen.scan.ScanResultViewModel
import com.mediwise.ui.screen.scan.ScanViewModel
import com.mediwise.ui.screen.splash.SplashScreen
import com.mediwise.ui.screen.stock.StockScreen
import com.mediwise.ui.screen.stock.StockViewModel

object Routes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val MAIN = "main"
    const val MEDICINE_LIST = "medicine/list"
    const val MEDICINE_ADD = "medicine/add"
    const val MEDICINE_DETAIL = "medicine/detail/{medicineId}"
    const val REMINDER_SETTING = "reminder/{medicineId}"
    const val HISTORY = "history"
    const val MISSED = "history/missed"
    const val POINTS = "points"
    const val MALL = "mall"
    const val ADDRESS_LIST = "address/list"
    const val ADDRESS_EDIT = "address/edit"
    const val ADDRESS_EDIT_ID = "address/edit/{addressId}"
    fun addressEdit(addressId: String? = null): String =
        if (addressId.isNullOrBlank()) ADDRESS_EDIT else "address/edit/$addressId"
    const val ABOUT = "about"
    const val PROFILE_EDIT = "profile/edit"
    const val LIBRARY = "library"
    const val LIBRARY_DETAIL = "library/detail/{libraryId}"
    const val FAMILY = "family"
    const val PHARMACY = "pharmacy"
    const val CAMERA = "camera"
    const val SCAN_RESULT = "scan/result/{medicineId}"
    const val STOCK = "stock"
    const val FEEDBACK = "feedback"

    fun medicineDetail(id: Long, targetLabel: String? = null, targetAvatarUrl: String? = null): String {
        val base = "medicine/detail/$id"
        if (targetLabel.isNullOrBlank()) return base
        val avatarParam = targetAvatarUrl?.takeIf { it.isNotBlank() }
            ?.let { "&targetAvatar=${Uri.encode(it)}" }.orEmpty()
        return "$base?targetLabel=${Uri.encode(targetLabel)}$avatarParam"
    }
    fun medicineAdd(targetUserId: String?, targetLabel: String? = null): String =
        withScope(MEDICINE_ADD, targetUserId, targetLabel)
    fun medicineList(targetUserId: String?, targetLabel: String?, targetAvatarUrl: String? = null) =
        withScope(MEDICINE_LIST, targetUserId, targetLabel, targetAvatarUrl)
    fun history(targetUserId: String?, targetLabel: String?, targetAvatarUrl: String? = null) =
        withScope(HISTORY, targetUserId, targetLabel, targetAvatarUrl)
    fun missed(targetUserId: String?, targetLabel: String?, targetAvatarUrl: String? = null) =
        withScope(MISSED, targetUserId, targetLabel, targetAvatarUrl)
    fun stock(targetUserId: String?, targetLabel: String?, targetAvatarUrl: String? = null) =
        withScope(STOCK, targetUserId, targetLabel, targetAvatarUrl)
    fun reminderSetting(id: Long) = "reminder/$id"
    fun libraryDetail(id: Long) = "library/detail/$id"
    fun scanResult(id: Long) = "scan/result/$id"

    private fun withScope(
        base: String,
        targetUserId: String?,
        targetLabel: String?,
        targetAvatarUrl: String? = null
    ): String {
        if (targetUserId.isNullOrBlank()) return base
        val labelParam = targetLabel?.takeIf { it.isNotBlank() }
            ?.let { "&targetLabel=${Uri.encode(it)}" }.orEmpty()
        val avatarParam = targetAvatarUrl?.takeIf { it.isNotBlank() }
            ?.let { "&targetAvatar=${Uri.encode(it)}" }.orEmpty()
        return "$base?targetUserId=${Uri.encode(targetUserId)}$labelParam$avatarParam"
    }
}

private val scopePatternSuffix =
    "?targetUserId={targetUserId}&targetLabel={targetLabel}&targetAvatar={targetAvatar}"

private fun scopeArguments(): List<NamedNavArgument> = listOf(
    navArgument("targetUserId") { type = NavType.StringType; defaultValue = "" },
    navArgument("targetLabel") { type = NavType.StringType; defaultValue = "" },
    navArgument("targetAvatar") { type = NavType.StringType; defaultValue = "" }
)

/**
 * 顶层导航。登录成功后清空回退栈，避免返回键回到登录页。
 */
@Composable
fun MediWiseNavHost() {
    val navController = rememberNavController()
    val container = MediWiseApplication.instance.container

    val loginViewModel: LoginViewModel = viewModel(
        factory = viewModelFactory {
            initializer { LoginViewModel(container.authRepository) }
        }
    )

    /**
     * 登录态兜底守卫。
     *
     * 各 ViewModel 捕获 [com.mediwise.data.remote.UnauthorizedException] 后会清掉本地 session，
     * 但只有「首页」「扫药」「咨询」「我的」会把 unauthorized 冒泡成 onLoggedOut。
     * 用户若停在药箱、历史、积分等子页面，token 过期或被顶掉时只会看到报错、无法回到登录页。
     *
     * 这里直接订阅 [TokenStore.isLoggedInFlow]：本地会话消失就统一退回登录页。
     * 以「当前路由 + 登录态」作为 key，刻意避开启动时序问题：
     * 首帧 NavHost 尚未就绪时 currentDestination 为 null，此时不处理；
     * 等路由落地（登录页或主框架）后 key 变化会重新执行，再按真实登录态判断。
     */
    val isLoggedIn by container.tokenStore.isLoggedInFlow.collectAsStateWithLifecycle()
    val currentRoute by navController.currentBackStackEntryFlow
        .collectAsStateWithLifecycle(initialValue = navController.currentBackStackEntry)
    LaunchedEffect(isLoggedIn, currentRoute?.destination?.route) {
        val route = currentRoute?.destination?.route ?: return@LaunchedEffect
        // 欢迎页尚未决定去向，未登录时也不能提前踢到登录页
        if (!isLoggedIn && route != Routes.LOGIN && route != Routes.SPLASH) {
            navController.navigate(Routes.LOGIN) {
                // 清空整个回退栈，避免返回键回到已失效的页面
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // 扫药 ViewModel 提升到此层（Activity 作用域），供主框架与相机页共享
    val scanViewModel: ScanViewModel = viewModel(
        key = "scan-shared",
        factory = viewModelFactory {
            initializer {
                ScanViewModel(container.recognizeRepository)
            }
        }
    )

    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH,
        enterTransition = {
            slideInHorizontally(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                initialOffsetX = { it }
            )
        },
        exitTransition = {
            slideOutHorizontally(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                targetOffsetX = { -it / 4 }
            )
        },
        popEnterTransition = {
            slideInHorizontally(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                initialOffsetX = { -it / 4 }
            )
        },
        popExitTransition = {
            slideOutHorizontally(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                targetOffsetX = { it }
            )
        }
    ) {
        composable(
            route = Routes.SPLASH,
            exitTransition = {
                fadeOut(animationSpec = tween(420, easing = FastOutSlowInEasing)) +
                    scaleOut(
                        targetScale = 1.04f,
                        animationSpec = tween(420, easing = FastOutSlowInEasing)
                    )
            }
        ) {
            SplashScreen(
                onFinished = {
                    // 已登录直接进主框架，避免欢迎页后再闪一下登录表单
                    val dest = if (container.tokenStore.isLoggedIn) Routes.MAIN else Routes.LOGIN
                    navController.navigate(dest) {
                        popUpTo(Routes.SPLASH) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(
            route = Routes.LOGIN,
            enterTransition = {
                if (initialState.destination.route == Routes.SPLASH) {
                    fadeIn(animationSpec = tween(460, easing = FastOutSlowInEasing))
                } else {
                    slideInHorizontally(
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        initialOffsetX = { it }
                    )
                }
            }
        ) {
            LoginScreen(
                viewModel = loginViewModel,
                onLoggedIn = {
                    // 防重复跳转：已在主框架时不处理，避免页面反复切换
                    val current = navController.currentDestination?.route
                    if (current != Routes.MAIN) {
                        navController.navigate(Routes.MAIN) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            )
        }

        composable(
            route = Routes.MAIN,
            enterTransition = {
                if (initialState.destination.route == Routes.SPLASH) {
                    fadeIn(animationSpec = tween(460, easing = FastOutSlowInEasing))
                } else {
                    slideInHorizontally(
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        initialOffsetX = { it }
                    )
                }
            }
        ) {
            MainScreen(
                onLoggedOut = {
                    val current = navController.currentDestination?.route
                    if (current != Routes.LOGIN) {
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(Routes.MAIN) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
                onOpenMedicineList = { target ->
                    navController.navigate(Routes.medicineList(target?.userId, target?.label, target?.avatarUrl))
                },
                onOpenHistory = { target ->
                    navController.navigate(Routes.history(target?.userId, target?.label, target?.avatarUrl))
                },
                onOpenMissedStats = { target ->
                    navController.navigate(Routes.missed(target?.userId, target?.label, target?.avatarUrl))
                },
                onOpenPoints = { navController.navigate(Routes.POINTS) },
                onOpenMall = { navController.navigate(Routes.MALL) },
                onOpenAddress = { navController.navigate(Routes.ADDRESS_LIST) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                onOpenProfile = { navController.navigate(Routes.PROFILE_EDIT) },
                onOpenLibrary = { navController.navigate(Routes.LIBRARY) },
                onOpenCamera = { navController.navigate(Routes.CAMERA) },
                onOpenManualAdd = { navController.navigate(Routes.medicineAdd(null)) },
                onOpenScanResult = { id -> navController.navigate(Routes.scanResult(id)) },
                scanViewModel = scanViewModel,
                onOpenFamily = { navController.navigate(Routes.FAMILY) },
                onOpenPharmacy = { navController.navigate(Routes.PHARMACY) },
                onOpenStock = { target ->
                    navController.navigate(Routes.stock(target?.userId, target?.label, target?.avatarUrl))
                },
                onOpenFeedback = { navController.navigate(Routes.FEEDBACK) }
            )
        }

        // ===== 扫药识别结果（独立页：核对 + 联网复查）=====
        composable(
            route = Routes.SCAN_RESULT,
            arguments = listOf(navArgument("medicineId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("medicineId") ?: return@composable
            val vm: ScanResultViewModel = viewModel(
                key = "scan-result-$id",
                factory = viewModelFactory {
                    initializer {
                        ScanResultViewModel(
                            id,
                            container.recognizeRepository,
                            container.medicineHub.medicines,
                            container.familyRepository,
                            container.tokenStore.accountId
                        )
                    }
                }
            )
            ScanResultScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenReminder = { userMedicineId ->
                    navController.navigate(Routes.reminderSetting(userMedicineId)) {
                        // 入箱设提醒后不必再回到结果页
                        popUpTo(Routes.SCAN_RESULT) { inclusive = true }
                    }
                },
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        // ===== 我的药箱（范围由「我的-用药管理」路由参数显式指定）=====
        composable(
            route = Routes.MEDICINE_LIST + scopePatternSuffix,
            arguments = scopeArguments()
        ) { entry ->
            val targetId = entry.arguments?.getString("targetUserId")?.takeIf { it.isNotBlank() }
            val targetLabel = targetId?.let {
                entry.arguments?.getString("targetLabel")?.takeIf { label -> label.isNotBlank() } ?: "家人"
            }
            val targetAvatar = targetId?.let {
                entry.arguments?.getString("targetAvatar")?.takeIf { url -> url.isNotBlank() }
            }
            val vm: MedicineListViewModel = viewModel(
                key = "medicine-list-${targetId ?: "self"}",
                factory = viewModelFactory {
                    initializer { MedicineListViewModel(container.medicineHub.medicines, targetId) }
                }
            )
            MedicineListScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onAdd = { navController.navigate(Routes.medicineAdd(targetId, targetLabel)) },
                onOpenDetail = { id ->
                    navController.navigate(Routes.medicineDetail(id, targetLabel, targetAvatar))
                },
                scopeLabel = targetLabel,
                scopeAvatarUrl = targetAvatar
            )
        }

        composable(
            route = "${Routes.MEDICINE_ADD}" + scopePatternSuffix,
            arguments = scopeArguments()
        ) { entry ->
            val initialTargetId = entry.arguments?.getString("targetUserId")?.takeIf { it.isNotBlank() }
            val initialTargetLabel = entry.arguments?.getString("targetLabel")?.takeIf { it.isNotBlank() }
            val vm: AddMedicineViewModel = viewModel(
                key = "medicine-add-${initialTargetId ?: "self"}",
                factory = viewModelFactory {
                    initializer {
                        AddMedicineViewModel(
                            container.medicineHub.medicines,
                            container.familyRepository,
                            container.tokenStore.accountId,
                            initialTargetId,
                            initialTargetLabel
                        )
                    }
                }
            )
            AddMedicineScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onSaved = { id, savedTargetId, label ->
                    navController.popBackStack()
                    navController.navigate(
                        Routes.medicineDetail(id, label.takeIf { savedTargetId != null })
                    )
                }
            )
        }

        composable(
            route = Routes.MEDICINE_DETAIL + "?targetLabel={targetLabel}&targetAvatar={targetAvatar}",
            arguments = listOf(
                navArgument("medicineId") { type = NavType.LongType },
                navArgument("targetLabel") { type = NavType.StringType; defaultValue = "" },
                navArgument("targetAvatar") { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val id = entry.arguments?.getLong("medicineId") ?: return@composable
            val label = entry.arguments?.getString("targetLabel")?.takeIf { it.isNotBlank() }
            val avatar = entry.arguments?.getString("targetAvatar")?.takeIf { it.isNotBlank() }
            val vm: MedicineDetailViewModel = viewModel(
                key = "medicine-detail-$id",
                factory = viewModelFactory {
                    initializer {
                        MedicineDetailViewModel(
                            id,
                            container.medicineHub.medicines,
                            container.medicineHub.reminders,
                            container.reminderNotifier,
                            container.tokenStore.accountId
                        )
                    }
                }
            )
            MedicineDetailScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onEditReminder = { navController.navigate(Routes.reminderSetting(id)) },
                scopeLabel = label,
                scopeAvatarUrl = avatar
            )
        }

        composable(
            route = Routes.REMINDER_SETTING,
            arguments = listOf(navArgument("medicineId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("medicineId") ?: return@composable
            val vm: ReminderSettingViewModel = viewModel(
                key = "reminder-$id",
                factory = viewModelFactory {
                    initializer {
                        ReminderSettingViewModel(
                            id,
                            container.medicineHub.medicines,
                            container.medicineHub.reminders,
                            container.reminderNotifier
                        )
                    }
                }
            )
            ReminderSettingScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable(
            route = Routes.HISTORY + scopePatternSuffix,
            arguments = scopeArguments()
        ) { entry ->
            val targetId = entry.arguments?.getString("targetUserId")?.takeIf { it.isNotBlank() }
            val targetLabel = targetId?.let {
                entry.arguments?.getString("targetLabel")?.takeIf { label -> label.isNotBlank() } ?: "家人"
            }
            val targetAvatar = targetId?.let {
                entry.arguments?.getString("targetAvatar")?.takeIf { url -> url.isNotBlank() }
            }
            val vm: HistoryViewModel = viewModel(
                key = "history-${targetId ?: "self"}",
                factory = viewModelFactory {
                    initializer { HistoryViewModel(container.apiService, targetId) }
                }
            )
            HistoryScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                scopeLabel = targetLabel,
                scopeAvatarUrl = targetAvatar
            )
        }

        composable(
            route = Routes.MISSED + scopePatternSuffix,
            arguments = scopeArguments()
        ) { entry ->
            val targetId = entry.arguments?.getString("targetUserId")?.takeIf { it.isNotBlank() }
            val targetLabel = targetId?.let {
                entry.arguments?.getString("targetLabel")?.takeIf { label -> label.isNotBlank() } ?: "家人"
            }
            val targetAvatar = targetId?.let {
                entry.arguments?.getString("targetAvatar")?.takeIf { url -> url.isNotBlank() }
            }
            val vm: HistoryViewModel = viewModel(
                key = "history-missed-${targetId ?: "self"}",
                factory = viewModelFactory {
                    initializer { HistoryViewModel(container.apiService, targetId) }
                }
            )
            HistoryScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                startOnMissed = true,
                scopeLabel = targetLabel,
                scopeAvatarUrl = targetAvatar
            )
        }

        composable(Routes.POINTS) {
            val vm: PointsViewModel = viewModel(
                key = "points",
                factory = viewModelFactory {
                    initializer { PointsViewModel(container.apiService) }
                }
            )
            PointsScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        // ===== 积分商城 =====
        composable(Routes.MALL) {
            val vm: MallViewModel = viewModel(
                key = "mall",
                factory = viewModelFactory {
                    initializer {
                        MallViewModel(
                            container.mallRepository,
                            container.addressRepository,
                            container.medicineHub.points
                        )
                    }
                }
            )
            MallScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenAddress = { navController.navigate(Routes.ADDRESS_LIST) }
            )
        }

        // ===== 收货地址 =====
        composable(Routes.ADDRESS_LIST) {
            val vm: AddressListViewModel = viewModel(
                key = "address-list",
                factory = viewModelFactory {
                    initializer { AddressListViewModel(container.addressRepository) }
                }
            )
            AddressListScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onAdd = { navController.navigate(Routes.addressEdit()) },
                onEdit = { addr -> navController.navigate(Routes.addressEdit(addr.addressId)) }
            )
        }

        composable(Routes.ADDRESS_EDIT) {
            val vm: AddressEditViewModel = viewModel(
                key = "address-edit-new",
                factory = viewModelFactory {
                    initializer { AddressEditViewModel(container.addressRepository) }
                }
            )
            AddressEditScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.ADDRESS_EDIT_ID,
            arguments = listOf(navArgument("addressId") { type = NavType.StringType })
        ) { entry ->
            val addressId = entry.arguments?.getString("addressId")
            val vm: AddressEditViewModel = viewModel(
                key = "address-edit-$addressId",
                factory = viewModelFactory {
                    initializer {
                        AddressEditViewModel(container.addressRepository, addressId)
                    }
                }
            )
            AddressEditScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        composable(Routes.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.PROFILE_EDIT) {
            val vm: ProfileEditViewModel = viewModel(
                key = "profile-edit",
                factory = viewModelFactory {
                    initializer {
                        ProfileEditViewModel(container.userRepository, container.authRepository)
                    }
                }
            )
            ProfileEditScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        // ===== 药品库 =====
        composable(Routes.LIBRARY) {
            val vm: LibraryViewModel = viewModel(
                key = "library",
                factory = viewModelFactory {
                    initializer {
                        LibraryViewModel(
                            container.libraryRepository,
                            container.medicineHub.medicines
                        )
                    }
                }
            )
            LibraryScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenDetail = { id -> navController.navigate(Routes.libraryDetail(id)) }
            )
        }

        composable(
            route = Routes.LIBRARY_DETAIL,
            arguments = listOf(navArgument("libraryId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("libraryId") ?: return@composable
            val vm: LibraryDetailViewModel = viewModel(
                key = "library-detail-$id",
                factory = viewModelFactory {
                    initializer {
                        LibraryDetailViewModel(
                            id,
                            container.libraryRepository,
                            container.medicineHub.medicines
                        )
                    }
                }
            )
            LibraryDetailScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        // ===== 家庭关怀 =====
        composable(Routes.FAMILY) {
            val vm: FamilyViewModel = viewModel(
                key = "family",
                factory = viewModelFactory {
                    initializer {
                        FamilyViewModel(container.familyRepository, container.authRepository)
                    }
                }
            )
            FamilyScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        // ===== 附近药店 =====
        composable(Routes.PHARMACY) {
            val vm: PharmacyViewModel = viewModel(
                key = "pharmacy",
                factory = viewModelFactory {
                    initializer { PharmacyViewModel(container.pharmacyRepository) }
                }
            )
            PharmacyScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        // ===== 相机拍照（药品识别）=====
        // 使用 NavHost 外层创建、Activity 作用域的 ScanViewModel，
        // 保证拍照结果能直接回显到主框架的「扫药」Tab。
        composable(Routes.CAMERA) {
            val scanState by scanViewModel.state.collectAsStateWithLifecycle()
            val remaining = (MAX_SCAN_IMAGES - scanState.pendingImages.size).coerceAtLeast(1)
            CameraCaptureScreen(
                maxShots = remaining,
                onCaptured = { shots ->
                    // 多拍结果加入扫药待识别队列，由用户点「开始识别」一并提交
                    scanViewModel.addCapturedShots(shots)
                    navController.popBackStack()
                },
                onCancel = { navController.popBackStack() }
            )
        }

        // ===== 药品余量监控 =====
        composable(
            route = Routes.STOCK + scopePatternSuffix,
            arguments = scopeArguments()
        ) { entry ->
            val targetId = entry.arguments?.getString("targetUserId")?.takeIf { it.isNotBlank() }
            val targetLabel = targetId?.let {
                entry.arguments?.getString("targetLabel")?.takeIf { label -> label.isNotBlank() } ?: "家人"
            }
            val targetAvatar = targetId?.let {
                entry.arguments?.getString("targetAvatar")?.takeIf { url -> url.isNotBlank() }
            }
            val vm: StockViewModel = viewModel(
                key = "stock-${targetId ?: "self"}",
                factory = viewModelFactory {
                    initializer { StockViewModel(container.stockRepository, targetId) }
                }
            )
            StockScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenMedicine = { id ->
                    navController.navigate(Routes.medicineDetail(id, targetLabel, targetAvatar))
                },
                scopeLabel = targetLabel,
                scopeAvatarUrl = targetAvatar
            )
        }

        // ===== 意见反馈 =====
        composable(Routes.FEEDBACK) {
            val vm: FeedbackViewModel = viewModel(
                key = "feedback",
                factory = viewModelFactory {
                    initializer { FeedbackViewModel(container.feedbackRepository) }
                }
            )
            FeedbackScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }
    }
}
