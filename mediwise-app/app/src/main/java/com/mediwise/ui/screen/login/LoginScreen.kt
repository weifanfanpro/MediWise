package com.mediwise.ui.screen.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/* ============================================================================
 * 登录页 · Material 3 + 智药助理蓝白品牌
 *
 * - 气氛层：浅蓝径向光斑，替代纯色平铺，仍保持医疗感
 * - 品牌区：首屏主角是「智药助理」标记 + 一句产品承诺
 * - 表单卡：Surface 卡片承载 OutlinedTextField，品牌色只用于主按钮与焦点
 * - 无障碍：图标按钮 ≥48dp、contentDescription、错误态用 error 色
 * - 动效：入场错落入场一次；主按钮按压缩放反馈
 * ========================================================================== */

/** 入场时长与错落间隔 */
private const val ENTER_MS = 480
private const val ENTER_STAGGER_MS = 80

/**
 * 登录 / 注册页（账号密码，不依赖微信）。
 *
 * @param viewModel 登录页状态
 * @param onLoggedIn 登录或注册成功回调
 */
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onLoggedIn: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val isRegister = state.mode == AuthMode.REGISTER

    // 已登录则跳过闪现
    LaunchedEffect(Unit) {
        viewModel.skipIfLoggedIn()
    }
    // 一次性登录成功事件
    LaunchedEffect(Unit) {
        viewModel.loggedIn.collect { onLoggedIn() }
    }

    // 入场只播一次，重组不重播
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // 气氛层：右上 / 左下两枚柔光，让首屏有深度但不抢内容
        AtmosphereBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                // 背景全屏延伸；顶底分别避让状态栏与手势条
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(40.dp))

            // ---------- 品牌区 ----------
            EnterItem(enterState, index = 0) { BrandHero() }

            Spacer(Modifier.height(28.dp))

            EnterItem(enterState, index = 1) {
                Text(
                    text = if (isRegister) "建立你的用药档案" else "每次用药，都有人替你记着",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    ),
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(10.dp))

            EnterItem(enterState, index = 2) {
                Text(
                    text = if (isRegister) {
                        "只需账号与密码，之后可在任意安卓设备登录。"
                    } else {
                        "按点提醒、按时打卡，家人的用药也在一处看。"
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                )
            }

            Spacer(Modifier.height(28.dp))

            // ---------- 表单卡 ----------
            EnterItem(enterState, index = 3) {
                AuthFormCard(
                    state = state,
                    isRegister = isRegister,
                    viewModel = viewModel,
                    onMoveFocusDown = { focusManager.moveFocus(FocusDirection.Down) },
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.submit()
                    }
                )
            }

            Spacer(Modifier.height(16.dp))

            // ---------- 模式切换 + 协议 ----------
            EnterItem(enterState, index = 4) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isRegister) "已经有账号了？" else "还没有账号？",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        TextButton(
                            onClick = {
                                viewModel.switchMode(
                                    if (isRegister) AuthMode.LOGIN else AuthMode.REGISTER
                                )
                            },
                            // 保证可点区域 ≥ 48dp 高度
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = if (isRegister) "去登录" else "创建一个",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Brand
                            )
                        }
                    }

                    Text(
                        text = "登录即表示同意《用户协议》与《隐私政策》",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 8.dp)
                    )

                    // Debug 可见：确认安装包实际打到的后端地址，避免改完 local.properties 未重装
                    if (com.mediwise.BuildConfig.DEBUG) {
                        Text(
                            text = "API ${com.mediwise.BuildConfig.API_BASE_URL}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 24.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 浅蓝氛围光斑：两枚半透明椭圆叠在 AppBackground 上，制造柔和景深。
 */
@Composable
private fun AtmosphereBackdrop() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(280.dp)
                .align(Alignment.TopEnd)
                .offset(x = 60.dp, y = (-40).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLighter.copy(alpha = 0.55f),
                            BrandTint.copy(alpha = 0.0f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-50).dp, y = 40.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLight.copy(alpha = 0.28f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * 品牌英雄区：圆形主色容器 + 产品名，首屏品牌信号足够强。
 */
@Composable
private fun BrandHero() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Brand, BrandLight)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LocalHospital,
                contentDescription = "智药助理",
                tint = Color.White,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "智药助理",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "MediWise",
            style = MaterialTheme.typography.labelMedium,
            color = TextTertiary
        )
    }
}

/**
 * 白底表单卡片：账号 / 密码 /（注册时）确认密码与昵称。
 */
@Composable
private fun AuthFormCard(
    state: LoginUiState,
    isRegister: Boolean,
    viewModel: LoginViewModel,
    onMoveFocusDown: () -> Unit,
    onSubmit: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AuthTextField(
                value = state.account,
                onValueChange = viewModel::onAccountChange,
                label = "账号",
                placeholder = "4-32 位字母、数字或下划线",
                leadingIcon = Icons.Filled.Person,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
                enabled = !state.loading,
                isError = state.account.isNotEmpty() && !state.accountValid,
                onImeAction = onMoveFocusDown
            )

            AuthTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                label = "密码",
                placeholder = "6-32 位",
                leadingIcon = Icons.Filled.Lock,
                keyboardType = KeyboardType.Password,
                imeAction = if (isRegister) ImeAction.Next else ImeAction.Done,
                enabled = !state.loading,
                isError = state.password.isNotEmpty() && !state.passwordValid,
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailing = {
                    // 显隐切换：48dp 热区 + contentDescription
                    IconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier.semantics {
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码"
                        }
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Filled.VisibilityOff
                            } else {
                                Icons.Filled.Visibility
                            },
                            contentDescription = null,
                            tint = TextTertiary
                        )
                    }
                },
                onImeAction = {
                    if (isRegister) onMoveFocusDown() else onSubmit()
                }
            )

            if (isRegister) {
                AuthTextField(
                    value = state.confirmPassword,
                    onValueChange = viewModel::onConfirmPasswordChange,
                    label = "确认密码",
                    placeholder = "再次输入上面的密码",
                    leadingIcon = Icons.Filled.Lock,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                    enabled = !state.loading,
                    isError = state.confirmPassword.isNotEmpty() && !state.passwordMatch,
                    visualTransformation = PasswordVisualTransformation(),
                    onImeAction = onMoveFocusDown
                )

                AuthTextField(
                    value = state.nickName,
                    onValueChange = viewModel::onNickNameChange,
                    label = "昵称（选填）",
                    placeholder = "不填则使用账号名",
                    leadingIcon = Icons.Outlined.Badge,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                    enabled = !state.loading,
                    isError = false,
                    onImeAction = onSubmit
                )
            }

            // 7 天免登录：勾选后保持会话，并记住账号密码方便回填
            if (!isRegister) {
                RememberLoginRow(
                    checked = state.rememberLogin,
                    enabled = !state.loading,
                    onCheckedChange = viewModel::onRememberLoginChange
                )
            }

            // 实时校验 / 服务端错误
            val hint = state.formHint
            if (hint != null) {
                ErrorHint(hint)
            }
            state.error?.let { ErrorHint(it) }

            Spacer(Modifier.height(4.dp))

            PrimaryLoginButton(
                label = if (isRegister) "创建账号" else "登录",
                loading = state.loading,
                enabled = state.canSubmit,
                onClick = onSubmit
            )
        }
    }
}

/**
 * Material 3 OutlinedTextField，统一品牌描边与错误色。
 */
@Composable
private fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    leadingIcon: ImageVector,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    enabled: Boolean,
    isError: Boolean,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    onImeAction: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        isError = isError,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (isError) Danger else Brand.copy(alpha = 0.75f)
            )
        },
        trailingIcon = trailing,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() }
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Brand,
            unfocusedBorderColor = BrandTint.copy(alpha = 0.55f),
            errorBorderColor = Danger,
            focusedLabelColor = Brand,
            cursorColor = Brand,
            focusedLeadingIconColor = Brand,
            unfocusedLeadingIconColor = Brand.copy(alpha = 0.75f),
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            errorContainerColor = Color.White
        )
    )
}

/** 7 天免登录勾选：整行可点，文案说明会话保持与账号回填。 */
@Composable
private fun RememberLoginRow(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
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
        Column(modifier = Modifier.padding(start = 2.dp)) {
            Text(
                text = "7天免登录",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
            )
            Text(
                text = "勾选后保持登录，并记住账号密码",
                style = MaterialTheme.typography.bodySmall.copy(color = TextTertiary)
            )
        }
    }
}

/** 错误提示行：圆点 + 文案 */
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

/**
 * 主操作按钮：全页唯一实心强调色；按压微缩 + 加载锁定。
 */
@Composable
private fun PrimaryLoginButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "login-btn-press"
    )

    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Brand,
            contentColor = Color.White,
            disabledContainerColor = Brand.copy(alpha = 0.35f),
            disabledContentColor = Color.White.copy(alpha = 0.85f)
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
                    fontSize = 16.sp
                )
            )
        }
    }
}

/**
 * 入场动画包装：按 index 错落淡入上浮，整页只播一次。
 */
@Composable
private fun EnterItem(
    enterState: MutableTransitionState<Boolean>,
    index: Int,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visibleState = enterState,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = ENTER_MS,
                delayMillis = index * ENTER_STAGGER_MS
            )
        ) + slideInVertically(
            animationSpec = tween(
                durationMillis = ENTER_MS,
                delayMillis = index * ENTER_STAGGER_MS
            ),
            initialOffsetY = { it / 8 }
        )
    ) {
        content()
    }
}
