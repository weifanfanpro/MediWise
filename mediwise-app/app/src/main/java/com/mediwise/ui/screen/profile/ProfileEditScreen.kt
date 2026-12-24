package com.mediwise.ui.screen.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.ImageUtil
import com.mediwise.common.MediaUrls
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.UserRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class ProfileEditUiState(
    val nickName: String = "",
    val account: String = "",
    val accountId: String = "",
    val phone: String = "",
    val email: String = "",
    val avatarUrl: String? = null,
    /** 本地新选头像，用于即时预览 */
    val pendingAvatar: Uri? = null,
    val uploadingAvatar: Boolean = false,
    val saving: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val saved: Boolean = false,
    val unauthorized: Boolean = false
) {
    /** 昵称必填 */
    val nickNameValid: Boolean get() = nickName.trim().isNotEmpty()

    /** 手机号：空 或 11 位国内号 */
    val phoneValid: Boolean
        get() = phone.isBlank() || Regex("^1\\d{10}$").matches(phone.trim())

    /** 邮箱：空 或 简单邮箱格式 */
    val emailValid: Boolean
        get() = email.isBlank() ||
            Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$").matches(email.trim())

    val canSave: Boolean
        get() = !saving && !uploadingAvatar && nickNameValid && phoneValid && emailValid
}

class ProfileEditViewModel(
    private val userRepository: UserRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProfileEditUiState(
            nickName = authRepository.nickName.orEmpty(),
            account = authRepository.account.orEmpty(),
            accountId = authRepository.accountId.orEmpty(),
            phone = authRepository.phone.orEmpty(),
            email = authRepository.email.orEmpty(),
            avatarUrl = authRepository.avatarUrl
        )
    )
    val state: StateFlow<ProfileEditUiState> = _state.asStateFlow()

    init {
        // 进入页时从服务端拉最新资料，避免本地缓存过期
        refresh()
    }

    fun onNickNameChange(v: String) = _state.update { it.copy(nickName = v, error = null) }
    fun onPhoneChange(v: String) = _state.update {
        // 只保留数字，最多 11 位，方便输入
        it.copy(phone = v.filter { ch -> ch.isDigit() }.take(11), error = null)
    }
    fun onEmailChange(v: String) = _state.update { it.copy(email = v, error = null) }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                authRepository.refreshProfile()
                _state.update {
                    it.copy(
                        loading = false,
                        nickName = authRepository.nickName.orEmpty(),
                        account = authRepository.account.orEmpty(),
                        accountId = authRepository.accountId.orEmpty(),
                        phone = authRepository.phone.orEmpty(),
                        email = authRepository.email.orEmpty(),
                        avatarUrl = authRepository.avatarUrl
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (_: Exception) {
                // 离线时保留本地缓存展示
                _state.update { it.copy(loading = false) }
            }
        }
    }

    /**
     * 选择头像后立即上传，成功后刷新本地缓存的头像地址。
     */
    fun uploadAvatar(bytes: ByteArray, previewUri: Uri) {
        if (_state.value.uploadingAvatar) return
        _state.update { it.copy(uploadingAvatar = true, pendingAvatar = previewUri, error = null) }
        viewModelScope.launch {
            try {
                val url = userRepository.uploadAvatar(bytes)
                authRepository.refreshProfile()
                _state.update {
                    it.copy(
                        uploadingAvatar = false,
                        avatarUrl = url.ifBlank { authRepository.avatarUrl },
                        toast = "头像已更新"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(uploadingAvatar = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        uploadingAvatar = false,
                        pendingAvatar = null,
                        error = e.toUserMessage(ErrorMessageConstants.AVATAR_UPLOAD_FAILED)
                    )
                }
            }
        }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) {
            _state.update {
                it.copy(
                    error = when {
                        !s.nickNameValid -> "请填写昵称"
                        !s.phoneValid -> "请输入 11 位手机号"
                        !s.emailValid -> "邮箱格式不正确"
                        else -> null
                    }
                )
            }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                userRepository.updateProfile(
                    nickName = s.nickName.trim(),
                    phone = s.phone.trim(),
                    email = s.email.trim()
                )
                authRepository.refreshProfile()
                _state.update { it.copy(saving = false, saved = true, toast = "资料已保存") }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(saving = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 个人信息页：大头像英雄区 + 昵称 / 电话 / 邮箱表单。
 * Material 3 蓝白品牌风格，电话与邮箱可填可清空。
 */
@Composable
fun ProfileEditScreen(
    viewModel: ProfileEditViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    state.toast?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(1400)
            viewModel.consumeToast()
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bytes = ImageUtil.loadCompressed(context, uri, maxSide = 800, quality = 90)
            if (bytes != null) viewModel.uploadAvatar(bytes, uri)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // 顶栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.semantics { contentDescription = "返回" }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = TextPrimary
                    )
                }
                Text(
                    text = "个人信息",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))

            // ---------- 头像英雄区 ----------
            AvatarHero(
                state = state,
                onPick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )

            Spacer(Modifier.height(20.dp))

            // ---------- 基本资料 ----------
            Text(
                text = "基本资料",
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            AppCard {
                ProfileField(
                    value = state.nickName,
                    onValueChange = viewModel::onNickNameChange,
                    label = "昵称",
                    placeholder = "怎么称呼你",
                    leadingIcon = Icons.Filled.Person,
                    isError = state.nickName.isNotEmpty() && !state.nickNameValid,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                )
                Spacer(Modifier.height(14.dp))
                // 账号只读
                ReadOnlyRow(
                    icon = Icons.Filled.Badge,
                    label = "账号",
                    value = state.account.ifBlank {
                        state.accountId.removePrefix("app_").ifBlank { "—" }
                    }
                )
            }

            Spacer(Modifier.height(16.dp))

            // ---------- 联系方式 ----------
            Text(
                text = "联系方式",
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            AppCard {
                ProfileField(
                    value = state.phone,
                    onValueChange = viewModel::onPhoneChange,
                    label = "手机号",
                    placeholder = "选填，11 位手机号",
                    leadingIcon = Icons.Filled.Phone,
                    isError = !state.phoneValid,
                    supportingText = if (!state.phoneValid) "请输入 11 位手机号" else null,
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next
                )
                Spacer(Modifier.height(14.dp))
                ProfileField(
                    value = state.email,
                    onValueChange = viewModel::onEmailChange,
                    label = "邮箱",
                    placeholder = "选填，用于接收通知",
                    leadingIcon = Icons.Filled.Email,
                    isError = !state.emailValid,
                    supportingText = if (!state.emailValid) "邮箱格式不正确" else null,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done
                )
            }

            state.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = viewModel::save,
                enabled = state.canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics { contentDescription = "保存资料" },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Brand,
                    contentColor = Color.White,
                    disabledContainerColor = Brand.copy(alpha = 0.35f),
                    disabledContentColor = Color.White.copy(alpha = 0.85f)
                )
            ) {
                if (state.saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(
                        text = "保存",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "点击头像可更换图片，上传后即时生效；电话与邮箱为选填项。",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(32.dp))
        }

        // Toast
        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

/** 居中大头像 + 相机角标。 */
@Composable
private fun AvatarHero(
    state: ProfileEditUiState,
    onPick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.BottomEnd,
            modifier = Modifier.semantics { contentDescription = "更换头像" }
        ) {
            Box(
                modifier = Modifier
                    .size(108.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(Brand, BrandLight))
                    )
                    .clickable(enabled = !state.uploadingAvatar, onClick = onPick),
                contentAlignment = Alignment.Center
            ) {
                // 本地 pending 用 Uri；远端头像走 API 代理，避免直连 MinIO :9000
                val model: Any? = state.pendingAvatar
                    ?: MediaUrls.resolve(state.avatarUrl)
                when {
                    state.uploadingAvatar -> CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = Color.White
                    )
                    model != null -> AsyncImage(
                        model = model,
                        contentDescription = "头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(108.dp)
                            .clip(CircleShape)
                            .border(3.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    )
                    else -> Text(
                        text = (state.nickName.ifBlank { "药" }).take(1),
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            // 相机角标
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(2.dp, BrandTint, CircleShape)
                    .clickable(enabled = !state.uploadingAvatar, onClick = onPick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = state.nickName.ifBlank { "完善你的资料" },
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "点击头像更换照片",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
    }
}

/** 统一风格的资料输入框。 */
@Composable
private fun ProfileField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    leadingIcon: ImageVector,
    isError: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        isError = isError,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        supportingText = supportingText?.let { { Text(it) } },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (isError) Danger else Brand.copy(alpha = 0.75f)
            )
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Brand,
            unfocusedBorderColor = BrandTint.copy(alpha = 0.55f),
            errorBorderColor = Danger,
            focusedLabelColor = Brand,
            cursorColor = Brand,
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            errorContainerColor = Color.White
        )
    )
}

/** 只读信息行。 */
@Composable
private fun ReadOnlyRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppBackground)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Brand.copy(alpha = 0.75f),
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
        }
    }
}
