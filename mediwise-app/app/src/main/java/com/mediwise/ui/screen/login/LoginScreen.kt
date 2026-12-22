package com.mediwise.ui.screen.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.R
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

private val FieldShape = RoundedCornerShape(18.dp)
private val PillShape = RoundedCornerShape(28.dp)

/**
 * 登录 / 注册页。
 *
 * 结构参考已上线健康类 App 的登录页：品牌标、大标题、白底圆角输入、一颗主按钮。
 * 文案只保留操作本身，不放口号。登录与注册共用这一页，用顶部分段切换。
 */
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onLoggedIn: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val isRegister = state.mode == AuthMode.REGISTER

    LaunchedEffect(Unit) {
        viewModel.skipIfLoggedIn()
    }
    LaunchedEffect(Unit) {
        viewModel.loggedIn.collect { onLoggedIn() }
    }

    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        AuthBackdrop()

        AnimatedVisibility(
            visibleState = enterState,
            enter = fadeIn(tween(420))
        ) {
            // 整页锁在一屏内，不提供上下滑动；间距按可用高度收紧
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                val density = LocalDensity.current
                val imeVisible = WindowInsets.ime.getBottom(density) > 0
                // 注册字段更多，或屏幕偏矮、键盘弹出时，改用紧凑高度
                val compact = isRegister || maxHeight < 700.dp || imeVisible
                val gap = if (compact) 8.dp else 14.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                ) {
                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))

                    // 键盘弹出后收起品牌行，把高度留给输入框和按钮
                    if (!imeVisible) {
                        BrandRow(compact = compact)
                        Spacer(Modifier.height(if (compact) 12.dp else 20.dp))
                    }

                    AnimatedContent(
                        targetState = isRegister,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                        label = "auth-title"
                    ) { register ->
                        Text(
                            text = if (register) "注册" else "登录",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = if (compact) 28.sp else 32.sp,
                                lineHeight = if (compact) 34.sp else 40.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp
                            ),
                            color = TextPrimary
                        )
                    }

                    Spacer(Modifier.height(gap))

                    ModeSwitch(
                        isRegister = isRegister,
                        enabled = !state.loading,
                        compact = compact,
                        onSelect = { register ->
                            viewModel.switchMode(if (register) AuthMode.REGISTER else AuthMode.LOGIN)
                        }
                    )

                    Spacer(Modifier.height(gap))

                    AuthForm(
                        state = state,
                        isRegister = isRegister,
                        compact = compact,
                        viewModel = viewModel,
                        onMoveFocusDown = { focusManager.moveFocus(FocusDirection.Down) },
                        onSubmit = {
                            focusManager.clearFocus()
                            viewModel.submit()
                        }
                    )

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = if (isRegister) {
                            "注册即表示同意《用户协议》与《隐私政策》"
                        } else {
                            "登录即表示同意《用户协议》与《隐私政策》"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (com.mediwise.BuildConfig.DEBUG) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "API ${com.mediwise.BuildConfig.API_BASE_URL}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                }
            }
        }
    }
}

/** 顶部品牌行：真实胶囊标 + 产品名，和欢迎页同一套识别。 */
@Composable
private fun BrandRow(compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.ic_brand_logo),
            contentDescription = "智药助理",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(if (compact) 40.dp else 48.dp)
                .clip(RoundedCornerShape(if (compact) 9.dp else 11.dp))
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "智药助理",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
            Text(
                text = "MediWise",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = Brand
            )
        }
    }
}

/**
 * 登录 / 注册分段。选中项是白底胶囊，落在浅蓝轨道上。
 */
@Composable
private fun ModeSwitch(
    isRegister: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onSelect: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 42.dp else 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .padding(4.dp)
    ) {
        ModeTab(
            text = "登录",
            selected = !isRegister,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(false) }
        )
        ModeTab(
            text = "注册",
            selected = isRegister,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(true) }
        )
    }
}

@Composable
private fun ModeTab(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) Brand else TextSecondary
        )
    }
}

@Composable
private fun AuthForm(
    state: LoginUiState,
    isRegister: Boolean,
    compact: Boolean,
    viewModel: LoginViewModel,
    onMoveFocusDown: () -> Unit,
    onSubmit: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }
    val fieldGap = if (compact) 8.dp else 12.dp

    Column(verticalArrangement = Arrangement.spacedBy(fieldGap)) {
        AuthField(
            label = "账号",
            value = state.account,
            onValueChange = viewModel::onAccountChange,
            placeholder = "4-32 位字母、数字或下划线",
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
            enabled = !state.loading,
            isError = state.account.isNotEmpty() && !state.accountValid,
            compact = compact,
            onImeAction = onMoveFocusDown
        )

        AuthField(
            label = "密码",
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            placeholder = "6-32 位",
            keyboardType = KeyboardType.Password,
            imeAction = if (isRegister) ImeAction.Next else ImeAction.Done,
            enabled = !state.loading,
            isError = state.password.isNotEmpty() && !state.passwordValid,
            compact = compact,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailing = {
                PasswordToggle(
                    visible = passwordVisible,
                    onToggle = { passwordVisible = !passwordVisible }
                )
            },
            onImeAction = { if (isRegister) onMoveFocusDown() else onSubmit() }
        )

        AnimatedVisibility(visible = isRegister) {
            Column(verticalArrangement = Arrangement.spacedBy(fieldGap)) {
                AuthField(
                    label = "确认密码",
                    value = state.confirmPassword,
                    onValueChange = viewModel::onConfirmPasswordChange,
                    placeholder = "再次输入密码",
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                    enabled = !state.loading,
                    isError = state.confirmPassword.isNotEmpty() && !state.passwordMatch,
                    compact = compact,
                    visualTransformation = if (confirmVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailing = {
                        PasswordToggle(
                            visible = confirmVisible,
                            onToggle = { confirmVisible = !confirmVisible }
                        )
                    },
                    onImeAction = onMoveFocusDown
                )
                AuthField(
                    label = "昵称",
                    value = state.nickName,
                    onValueChange = viewModel::onNickNameChange,
                    placeholder = "选填，不填则使用账号",
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                    enabled = !state.loading,
                    isError = false,
                    compact = compact,
                    onImeAction = onSubmit
                )
            }
        }

        if (!isRegister) {
            RememberLoginRow(
                checked = state.rememberLogin,
                enabled = !state.loading,
                onCheckedChange = viewModel::onRememberLoginChange
            )
        }

        val hint = state.formHint
        if (hint != null) {
            ErrorHint(hint)
        }
        state.error?.let { ErrorHint(it) }

        PrimaryAuthButton(
            label = if (isRegister) "创建账号" else "登录",
            loading = state.loading,
            enabled = state.canSubmit,
            compact = compact,
            onClick = onSubmit
        )
    }
}

/**
 * 白底圆角输入。标签在框外，占位只作格式提示。
 * 聚焦时描品牌蓝边，出错时描红色边。
 */
@Composable
private fun AuthField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    enabled: Boolean,
    isError: Boolean,
    compact: Boolean,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    onImeAction: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> Danger
        focused -> Brand
        else -> Color.Transparent
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isError) Danger else TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = if (compact) 4.dp else 6.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 48.dp else 52.dp)
                .shadow(
                    elevation = if (focused) 6.dp else 0.dp,
                    shape = FieldShape,
                    ambientColor = Brand.copy(alpha = 0.10f),
                    spotColor = Brand.copy(alpha = 0.12f)
                )
                .clip(FieldShape)
                .background(Color.White)
                .border(1.5.dp, borderColor, FieldShape)
                .padding(start = 16.dp, end = if (trailing != null) 4.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focused = it.isFocused },
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(Brand),
                visualTransformation = visualTransformation,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeAction() },
                    onDone = { onImeAction() }
                ),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextTertiary
                            )
                        }
                        inner()
                    }
                }
            )
            trailing?.invoke()
        }
    }
}

@Composable
private fun PasswordToggle(visible: Boolean, onToggle: () -> Unit) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.semantics {
            contentDescription = if (visible) "隐藏密码" else "显示密码"
        }
    ) {
        Icon(
            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = null,
            tint = TextTertiary
        )
    }
}

/** 7 天免登录：勾选后保持会话，并记住账号密码方便回填。 */
@Composable
private fun RememberLoginRow(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = Brand,
                uncheckedColor = TextTertiary,
                checkmarkColor = Color.White
            )
        )
        Text(
            text = "7 天内免登录",
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}

@Composable
private fun ErrorHint(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "错误：$text" }
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Danger)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = Danger
        )
    }
}

/** 全宽胶囊主按钮，按压缩放。 */
@Composable
private fun PrimaryAuthButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "auth-btn-press"
    )

    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 48.dp else 52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = PillShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Brand,
            contentColor = Color.White,
            disabledContainerColor = Brand.copy(alpha = 0.38f),
            disabledContentColor = Color.White
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp
                )
            )
        }
    }
}

/**
 * 浅蓝洗底：顶部一层品牌蓝，右上和左下两枚柔光。
 * 颜色只用 App 自己的蓝，不用健康类参考里的紫。
 */
@Composable
private fun AuthBackdrop() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            BrandLighter.copy(alpha = 0.55f),
                            AppBackground
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.TopEnd)
                .offset(x = 48.dp, y = (-36).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(BrandLight.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(180.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-40).dp, y = 24.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(BrandTint.copy(alpha = 0.9f), Color.Transparent)
                    )
                )
        )
    }
}
