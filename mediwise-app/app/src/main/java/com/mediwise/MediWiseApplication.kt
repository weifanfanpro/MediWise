package com.mediwise

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mediwise.data.local.ChatPinStore
import com.mediwise.data.local.TokenStore
import com.mediwise.data.local.ViewScopeStore
import com.mediwise.data.remote.ApiClient
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.ChatStreamClient
import com.mediwise.data.repository.AddressRepository
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.FamilyRepository
import com.mediwise.data.repository.FeedbackRepository
import com.mediwise.data.repository.HomeRepository
import com.mediwise.data.repository.LibraryRepository
import com.mediwise.data.repository.MallRepository
import com.mediwise.data.repository.MedicineHub
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.PharmacyRepository
import com.mediwise.data.repository.PointsRepository
import com.mediwise.data.repository.RecognizeRepository
import com.mediwise.data.repository.ReminderRepository
import com.mediwise.data.repository.StockRepository
import com.mediwise.data.repository.UserRepository
import com.mediwise.data.remote.DevNetworkBinder
import com.mediwise.notification.ReminderNotifier
import com.mediwise.notification.ReminderScheduler

/**
 * 应用级依赖容器（轻量手写 DI，避免为骨架阶段引入 Hilt 的编译开销）。
 */
class AppContainer(application: Application) {

    val tokenStore: TokenStore = TokenStore(application)

    /** 咨询会话本地置顶。 */
    val chatPinStore: ChatPinStore = ChatPinStore(application)

    /** 咨询会话本地消息缓存（离线兜底）。 */
    val chatCacheStore: com.mediwise.data.local.ChatCacheStore = com.mediwise.data.local.ChatCacheStore(application)

    /** 家庭代看视角（我自己 / 某位家人）。需先于各 Repository 声明。 */
    val viewScopeStore: ViewScopeStore by lazy { ViewScopeStore(application) }

    private val api: ApiService by lazy { ApiClient.create(tokenStore) }

    /** 供轻量页面直接调用接口（无需独立仓库的只读查询）。 */
    val apiService: ApiService get() = api

    /** AI 对话 SSE 流式客户端。 */
    val chatStreamClient: ChatStreamClient by lazy { ChatStreamClient(tokenStore) }

    val authRepository: AuthRepository by lazy { AuthRepository(api, tokenStore) }

    val homeRepository: HomeRepository by lazy {
        HomeRepository(api, tokenStore, viewScopeStore)
    }

    val medicineHub: MedicineHub by lazy {
        MedicineHub(
            medicines = MedicineRepository(api, tokenStore),
            reminders = ReminderRepository(api, tokenStore),
            points = PointsRepository(api, tokenStore)
        )
    }

    val mallRepository: MallRepository by lazy { MallRepository(api, tokenStore) }

    val addressRepository: AddressRepository by lazy { AddressRepository(api, tokenStore) }

    val familyRepository: FamilyRepository by lazy { FamilyRepository(api, tokenStore) }

    val libraryRepository: LibraryRepository by lazy { LibraryRepository(api, tokenStore) }

    val pharmacyRepository: PharmacyRepository by lazy { PharmacyRepository(api, tokenStore) }

    val recognizeRepository: RecognizeRepository by lazy { RecognizeRepository(api, tokenStore) }

    val userRepository: UserRepository by lazy { UserRepository(api, tokenStore) }

    val feedbackRepository: FeedbackRepository by lazy { FeedbackRepository(api, tokenStore) }

    val stockRepository: StockRepository by lazy { StockRepository(api, tokenStore) }

    /** 本地通知调度（用药提醒）。 */
    val reminderNotifier: ReminderNotifier by lazy { ReminderNotifier(application) }
}

class MediWiseApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Debug 联调：强制走 WiFi，避免智能双通道导致访问电脑局域网 IP 超时
        DevNetworkBinder.bindToWifiIfNeeded(this)
        container = AppContainer(this)
        instance = this

        // 创建通知渠道（Android 8+ 必须在发出通知前创建）
        ReminderScheduler.ensureChannel(this)
    }

    /** 全局图片缓存：内存 25% + 磁盘 64MB，药品图片 / 头像复用。 */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    companion object {
        lateinit var instance: MediWiseApplication
            private set
    }
}
