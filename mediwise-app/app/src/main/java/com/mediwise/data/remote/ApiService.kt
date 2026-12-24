package com.mediwise.data.remote

import com.mediwise.data.model.AddMedicineRequest
import com.mediwise.data.model.AiChatMessagePage
import com.mediwise.data.model.AiChatResponse
import com.mediwise.data.model.AiChatSendRequest
import com.mediwise.data.model.AiChatSession
import com.mediwise.data.model.AppLoginRequest
import com.mediwise.data.model.AppRegisterRequest
import com.mediwise.data.model.BindFamilyRequest
import com.mediwise.data.model.CreateOrderRequest
import com.mediwise.data.model.CreatePendingRequest
import com.mediwise.data.model.CreateReminderPlanRequest
import com.mediwise.data.model.Dashboard
import com.mediwise.data.model.FamilyPendingMedicine
import com.mediwise.data.model.FamilyRelation
import com.mediwise.data.model.LoginResult
import com.mediwise.data.model.MallOrder
import com.mediwise.data.model.MallProduct
import com.mediwise.data.model.MedicineInfo
import com.mediwise.data.model.MedicineLibraryItem
import com.mediwise.data.model.PageResult
import com.mediwise.data.model.PointsLog
import com.mediwise.data.model.PointsWallet
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.SaveAddressRequest
import com.mediwise.data.model.ShippingAddress
import com.mediwise.data.model.TakeMedicineRequest
import com.mediwise.data.model.UpdateProfileRequest
import com.mediwise.data.model.UpdateUserMedicineRequest
import com.mediwise.data.model.UserInfo
import com.mediwise.data.model.UserMedicine
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.data.model.WebVerifyResult
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 后端 REST 接口映射。所有路径均以 /api 开头（baseUrl 不带尾斜杠）。
 */
interface ApiService {

    // ========== 认证 ==========

    /** 账号密码登录。 */
    @POST("api/app/auth/login")
    suspend fun appLogin(@Body body: AppLoginRequest): ApiResponse<LoginResult>

    /** 注册：成功后直接返回 token。 */
    @POST("api/app/auth/register")
    suspend fun appRegister(@Body body: AppRegisterRequest): ApiResponse<LoginResult>

    /** 当前登录用户信息。 */
    @GET("api/app/auth/me")
    suspend fun me(): ApiResponse<UserInfo>

    /** 退出登录：让服务端删除会话，当前 token 立即失效。 */
    @POST("api/app/auth/logout")
    suspend fun logout(): ApiResponse<Unit>

    // ========== 首页看板 ==========

    @GET("api/app/dashboard")
    suspend fun dashboard(
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<Dashboard>

    @GET("api/app/dashboard/missed-stats")
    suspend fun missedStats(
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<Map<String, Any?>>

    @GET("api/app/dashboard/history")
    suspend fun history(
        @Query("days") days: Int? = null,
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<List<Map<String, Any?>>>

    // ========== 我的药箱 ==========

    @POST("api/app/user-medicine")
    suspend fun addMedicine(@Body body: AddMedicineRequest): ApiResponse<UserMedicine>

    @POST("api/app/user-medicine/from-library/{libraryId}")
    suspend fun addMedicineFromLibrary(@Path("libraryId") libraryId: Long): ApiResponse<UserMedicine>

    @GET("api/app/user-medicine/list")
    suspend fun listMedicines(
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<List<UserMedicine>>

    @GET("api/app/user-medicine/{id}")
    suspend fun getMedicine(@Path("id") id: Long): ApiResponse<UserMedicineDetail>

    @PUT("api/app/user-medicine/{id}")
    suspend fun updateMedicine(
        @Path("id") id: Long,
        @Body body: UpdateUserMedicineRequest
    ): ApiResponse<UserMedicineDetail>

    @DELETE("api/app/user-medicine/{id}")
    suspend fun deleteMedicine(@Path("id") id: Long): ApiResponse<Unit>

    // ========== 提醒 ==========

    @POST("api/app/reminder/plan")
    suspend fun createPlan(@Body body: CreateReminderPlanRequest): ApiResponse<List<Reminder>>

    @GET("api/app/reminder/list")
    suspend fun listReminders(): ApiResponse<List<Reminder>>

    @GET("api/app/reminder/{id}")
    suspend fun getReminder(@Path("id") id: Long): ApiResponse<Reminder>

    @GET("api/app/reminder/drug-detail-rule")
    suspend fun getRemindersByMedicine(
        @Query("userMedicineId") userMedicineId: Long
    ): ApiResponse<List<Reminder>>

    @DELETE("api/app/reminder/{id}")
    suspend fun deleteReminder(@Path("id") id: Long): ApiResponse<Unit>

    /** 服药打卡，返回 ok / pointsDelta / pointsBalance。 */
    @POST("api/app/reminder/take")
    suspend fun takeMedicine(@Body body: TakeMedicineRequest): ApiResponse<Map<String, Any>>

    // ========== 积分 ==========

    @GET("api/app/points/wallet")
    suspend fun wallet(): ApiResponse<PointsWallet>

    @GET("api/app/points/logs")
    suspend fun pointsLogs(): ApiResponse<List<PointsLog>>

    // ========== 积分商城 ==========

    @GET("api/app/mall/products")
    suspend fun mallProducts(): ApiResponse<List<MallProduct>>

    @GET("api/app/mall/products/{productId}")
    suspend fun mallProduct(@Path("productId") productId: String): ApiResponse<MallProduct>

    @POST("api/app/mall/orders")
    suspend fun createOrder(@Body body: CreateOrderRequest): ApiResponse<MallOrder>

    @GET("api/app/mall/orders")
    suspend fun mallOrders(): ApiResponse<List<MallOrder>>

    @GET("api/app/mall/orders/{orderId}")
    suspend fun mallOrder(@Path("orderId") orderId: String): ApiResponse<MallOrder>

    @DELETE("api/app/mall/orders/{orderId}")
    suspend fun deleteOrder(@Path("orderId") orderId: String): ApiResponse<Unit>

    /** 模拟支付：把订单状态推进到下一阶段。 */
    @POST("api/app/mall/orders/{orderId}/advance")
    suspend fun advanceOrder(@Path("orderId") orderId: String): ApiResponse<Unit>

    // ========== 收货地址 ==========

    @GET("api/app/address/list")
    suspend fun addressList(): ApiResponse<List<ShippingAddress>>

    @GET("api/app/address/default")
    suspend fun defaultAddress(): ApiResponse<ShippingAddress>

    @POST("api/app/address")
    suspend fun saveAddress(@Body body: SaveAddressRequest): ApiResponse<Unit>

    @PUT("api/app/address/{addressId}/default")
    suspend fun setDefaultAddress(@Path("addressId") addressId: String): ApiResponse<Unit>

    @DELETE("api/app/address/{addressId}")
    suspend fun deleteAddress(@Path("addressId") addressId: String): ApiResponse<Unit>

    // ========== AI 咨询 ==========

    @GET("api/app/ai-chat/sessions")
    suspend fun chatSessions(): ApiResponse<List<AiChatSession>>

    @GET("api/app/ai-chat/sessions/{sessionId}")
    suspend fun chatSession(@Path("sessionId") sessionId: Long): ApiResponse<AiChatSession>

    @GET("api/app/ai-chat/sessions/{sessionId}/messages")
    suspend fun chatMessages(
        @Path("sessionId") sessionId: Long,
        @Query("offset") offset: Int,
        @Query("limit") limit: Int
    ): ApiResponse<AiChatMessagePage>

    @DELETE("api/app/ai-chat/sessions/{sessionId}")
    suspend fun deleteChatSession(@Path("sessionId") sessionId: Long): ApiResponse<Unit>

    @PUT("api/app/ai-chat/sessions/{sessionId}/title")
    suspend fun renameChatSession(
        @Path("sessionId") sessionId: Long,
        @Body body: Map<String, String>
    ): ApiResponse<AiChatSession>

    // ========== 用户资料 ==========

    @PUT("api/app/user/profile")
    suspend fun updateProfile(@Body body: UpdateProfileRequest): ApiResponse<Unit>

    /** 上传头像，返回 { "url": "..." }。后端会同时更新用户资料。 */
    @Multipart
    @POST("api/app/user/avatar")
    suspend fun uploadAvatar(@Part file: MultipartBody.Part): ApiResponse<Map<String, String>>

    // ========== 意见反馈 ==========

    @POST("api/app/feedback")
    suspend fun submitFeedback(@Body body: Map<String, String>): ApiResponse<Unit>

    // ========== 余量监控 ==========

    /** 余量预警汇总：thresholdDays / count / top[]. */
    @GET("api/app/dashboard/low-stock-summary")
    suspend fun lowStockSummary(
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<Map<String, Any?>>

    /** 全部低余量药品明细。 */
    @GET("api/app/dashboard/low-stock")
    suspend fun lowStock(
        @Query("targetUserId") targetUserId: String? = null
    ): ApiResponse<List<Map<String, Any?>>>

    // ========== 家庭关怀 ==========

    @GET("api/app/family/relations")
    suspend fun familyRelations(): ApiResponse<List<FamilyRelation>>

    @POST("api/app/family/bind")
    suspend fun bindFamily(@Body body: BindFamilyRequest): ApiResponse<Unit>

    @DELETE("api/app/family/unbind/{relationId}")
    suspend fun unbindFamily(@Path("relationId") relationId: Long): ApiResponse<Unit>

    @GET("api/app/family/pending/inbox")
    suspend fun pendingInbox(): ApiResponse<List<FamilyPendingMedicine>>

    @GET("api/app/family/pending/sent")
    suspend fun pendingSent(): ApiResponse<List<FamilyPendingMedicine>>

    @POST("api/app/family/pending")
    suspend fun createPending(@Body body: CreatePendingRequest): ApiResponse<Unit>

    @POST("api/app/family/pending/{id}/activate")
    suspend fun activatePending(@Path("id") id: Long): ApiResponse<Unit>

    @POST("api/app/family/pending/{id}/ignore")
    suspend fun ignorePending(@Path("id") id: Long): ApiResponse<Unit>

    // ========== 药品库 ==========

    @GET("api/app/medicine-library/list")
    suspend fun libraryList(
        @Query("page") page: Int = 1,
        @Query("size") size: Int = 20
    ): ApiResponse<PageResult<MedicineLibraryItem>>

    @GET("api/app/medicine-library/search")
    suspend fun librarySearch(
        @Query("keyword") keyword: String,
        @Query("page") page: Int = 1,
        @Query("size") size: Int = 20
    ): ApiResponse<PageResult<MedicineLibraryItem>>

    @GET("api/app/medicine-library/{id}")
    suspend fun libraryItem(@Path("id") id: Long): ApiResponse<MedicineLibraryItem>

    // ========== 附近药店 ==========

    @POST("api/app/pharmacy/nearby")
    suspend fun nearbyPharmacies(
        @Query("lat") lat: Double,
        @Query("lng") lng: Double,
        @Query("radius") radius: Int = 3000
    ): ApiResponse<List<Map<String, Any?>>>

    // ========== 拍照识别 ==========

    /** 多图一并识别；参数名 files，可传 1～6 张。 */
    @Multipart
    @POST("api/app/medicine/recognize")
    suspend fun recognizeMedicine(@Part files: List<MultipartBody.Part>): ApiResponse<MedicineInfo>

    @GET("api/app/medicine/{id}")
    suspend fun getMedicineArchive(@Path("id") id: Long): ApiResponse<MedicineInfo>

    /** 联网复查：DeepSeek 网页搜索 + 字段建议。 */
    @POST("api/app/medicine/{id}/web-verify")
    suspend fun webVerifyMedicine(@Path("id") id: Long): ApiResponse<WebVerifyResult>

    /** 采用联网建议后回写药档。 */
    @PUT("api/app/medicine/{id}")
    suspend fun updateMedicineArchive(
        @Path("id") id: Long,
        @Body body: MedicineInfo
    ): ApiResponse<MedicineInfo>

    /** 作废扫药结果（未入箱的 medicines 档案）。 */
    @POST("api/app/medicine/{id}/discard")
    suspend fun discardMedicineArchive(@Path("id") id: Long): ApiResponse<Unit>
}
