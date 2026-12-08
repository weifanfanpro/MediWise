package com.mediwise.ui.screen.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandActive
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/* ============================================================================
 * 登录页设计系统
 *
 * 参照 web 设计规范落地到 Compose：
 * - 中性优先：界面以白/纸灰为主，品牌蓝只承担一个强调角色（主按钮、焦点环、当前状态）
 * - 一套字号体系：标题 34sp / 区块标题 13sp / 正文 16sp / 说明 14sp，不用 11sp 以下的灰字
 * - 一套圆角体系：卡片 20dp / 控件 14dp / 小标签 10dp，同一层级页面内不出现第二种圆角
 * - 一套交互反馈：输入聚焦 1px→1.5px 墨色描边，按钮按压缩放 0.985，链接下划线
 * - 动效只在入场时出现一次：标题逐行浮现，表单块随后上浮，之后完全静止
 * - 不用渐变铺底、不用装饰性光晕，画面结构靠留白和字号对比来撑
 * ========================================================================== */

/** 页面背景：极浅的暖白，避免纯白与深色键盘托盘反差过大 */
private val LoginPageBackground = Color(0xFFF7F7F5)

/** 输入框默认描边：中性墨色的 12% 透明度，保持克制 */
private val FieldBorderIdle = Color(0x1F1A1712)

/** 输入框聚焦描边：近黑墨色，比品牌蓝更安静，聚焦感靠线宽变化承担 */
private val FieldBorderFocus = Color(0xFF1A1712)

/** 输入框聚焦时的柔和外环 */
private val FieldRingFocus = Color(0x141A1712)

/** 卡片底色 */
private val SurfaceCard = Color(0xFFFFFFFF)

/** 主按钮悬停/按压态的品牌深色 */
private val ActionPressed = BrandActive

/** 入场动画时长与曲线，统一在此调整 */
private const val ENTER_MS = 520
private const val ENTER_STAGGER_MS = 90

/**
 * 登录 / 注册页。账号密码方式，不依赖微信。
 *
 * 版式分三层，纵向依次落地：
 * 1. 品牌区：品牌标记 + 主标题（直接说明产品在做什么）+ 一句副文案
 * 2. 表单卡：白底卡片承载账号、密码、确认密码，颜色只在主按钮和错误提示上出现
 * 3. 页脚：切换登录/注册、协议说明，弱化但可点
 *
 * @param viewModel 登录页状态holder
 * @param onLoggedIn 登录或注册成功后的回调
 */
@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onLoggedIn: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    // 进入时：已登录则先发事件，避免登录页短暂闪现
    LaunchedEffect(Unit) {
        viewModel.skipIfLoggedIn()
    }

    // 订阅一次性登录成功事件（Channel 保证只消费一次，不会反复跳转）
    LaunchedEffect(Unit) {
        viewModel.loggedIn.collect {
            onLoggedIn()
        }
    }

    val isRegister = state.mode == AuthMode.REGISTER

    // 入场只播一次：MutableTransitionState 保证重组不会重播动画
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LoginPageBackground)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(Modifier.height(48.dp))

        // ---------- 1. 品牌区 ----------
        EnterItem(enterState, index = 0) { BrandMark() }

        Spacer(Modifier.height(28.dp))

        EnterItem(enterState, index = 1) {
            Text(
                text = if (isRegister) "建立你的用药档案" else "每次用药，都有人替你记着",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 34.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.5).sp
                ),
                color = TextPrimary
            )
        }

        Spacer(Modifier.height(12.dp))

        EnterItem(enterState, index = 2) {
            Text(
                text = if (isRegister) {
                    "只需账号与密码，之后可在任意安卓设备登录。"
                } else {
                    "按点提醒、按时打卡，家人的用药也在一处看。"
                },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    lineHeight = 24.sp
                ),
                color = TextSecondary
            )
        }

        Spacer(Modifier.height(32.dp))

        // ---------- 2. 表单卡 ----------
        EnterItem(enterState, index = 3) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceCard)
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                FieldLabel("账号")
                Spacer(Modifier.height(8.dp))
                LoginTextField(
                    value = state.account,
                    onValueChange = viewModel::onAccountChange,
                    placeholder = "4-32 位字母、数字或下划线",
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                    enabled = !state.loading,
                    isValid = state.account.isEmpty() || state.accountValid,
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )

                Spacer(Modifier.height(18.dp))

                FieldLabel("密码")
                Spacer(Modifier.height(8.dp))
                var passwordVisible by remember { mutableStateOf(false) }
                LoginTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    placeholder = "6-32 位",
                    keyboardType = KeyboardType.Password,
                    imeAction = if (isRegister) ImeAction.Next else ImeAction.Done,
                    enabled = !state.loading,
                    isValid = state.password.isEmpty() || state.passwordValid,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailing = {
                        Text(
                            text = if (passwordVisible) "隐藏" else "显示",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextTertiary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    passwordVisible = !passwordVisible
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    },
                    onNext = {
                        if (isRegister) {
                            focusManager.moveFocus(FocusDirection.Down)
                        } else {
                            focusManager.clearFocus()
                            viewModel.submit()
                        }
                    }
                )

                if (isRegister) {
                    Spacer(Modifier.height(18.dp))
                    FieldLabel("确认密码")
                    Spacer(Modifier.height(8.dp))
                    LoginTextField(
                        value = state.confirmPassword,
                        onValueChange = viewModel::onConfirmPasswordChange,
                        placeholder = "再次输入上面的密码",
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                        enabled = !state.loading,
                        isValid = state.confirmPassword.isEmpty() || state.passwordMatch,
                        visualTransformation = PasswordVisualTransformation(),
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    )

                    Spacer(Modifier.height(18.dp))
                    FieldLabel("昵称（选填）")
                    Spacer(Modifier.height(8.dp))
                    LoginTextField(
                        value = state.nickName,
                        onValueChange = viewModel::onNickNameChange,
                        placeholder = "不填则使用账号名",
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                        enabled = !state.loading,
                        isValid = true,
                        onNext = {
                            focusManager.clearFocus()
                            viewModel.submit()
                        }
                    )
                }

                // 表单实时提示：只在用户已输入后出现，避免打扰
                val hint = state.formHint
                if (hint != null) {
                    Spacer(Modifier.height(14.dp))
                    MessageLine(text = hint, tone = MessageTone.Error)
                }

                // 服务端错误
                state.error?.let { err ->
                    Spacer(Modifier.height(14.dp))
                    MessageLine(text = err, tone = MessageTone.Error)
                }

                Spacer(Modifier.height(24.dp))

                PrimaryAction(
                    label = if (isRegister) "创建账号" else "登录",
                    loading = state.loading,
                    enabled = state.canSubmit,
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.submit()
                    }
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // ---------- 3. 页脚：模式切换 + 协议 ----------
        EnterItem(enterState, index = 4) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRegister) "已经有账号了？" else "还没有账号？",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isRegister) "去登录" else "创建一个",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                viewModel.switchMode(
                                    if (isRegister) AuthMode.LOGIN else AuthMode.REGISTER
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "登录即表示同意《用户协议》与《隐私政策》",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = TextTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

/**
 * 入场动画包装：每个元素按 index 依次延迟出现，整体只播一次。
 *
 * @param enterState 页面级入场状态
 * @param index 元素的出场顺序，序号越大越晚
 * @param content 实际内容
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
            initialOffsetY = { it / 6 }
        )
    ) {
        content()
    }
}

/**
 * 品牌标记：应用名的首字方块 + 名称，替代原来的渐变铺底。
 * 用纯文字排版代替图形，避免在大屏上出现空心的装饰。
 */
@Composable
private fun BrandMark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(TextPrimary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "药",
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "智药助理",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium
            ),
            color = TextPrimary
        )
    }
}

/**
 * 字段标题：13sp、中等字重、句首大写，替代浮动 label，
 * 让输入内容本身成为视觉重心。
 *
 * @param text 标题文案
 */
@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        ),
        color = TextSecondary
    )
}

/**
 * 登录页统一样式的输入框。
 *
 * 视觉规则：默认 1dp 浅灰描边，聚焦时换成 1.5dp 墨色描边 + 柔和外环；
 * 校验失败时描边转为品牌警示色，但不拦截输入。
 */
@Composable
private fun LoginTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    enabled: Boolean,
    isValid: Boolean,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    onNext: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }

    val borderColor = when {
        !isValid -> Danger
        focused -> FieldBorderFocus
        else -> FieldBorderIdle
    }
    val borderWidth = if (focused) 1.5.dp else 1.dp
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                // 聚焦外环：用一层带内边距的底色模拟 3dp 软环，避免遮挡相邻元素
                if (focused) Modifier.background(FieldRingFocus, shape) else Modifier
            )
            .padding(if (focused) 3.dp else 0.dp)
            .clip(shape)
            .background(Color.White)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = TextTertiary
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = LocalTextStyle.current.merge(
                    MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                ),
                cursorBrush = SolidColor(Brand),
                visualTransformation = visualTransformation,
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onNext() },
                    onDone = { onNext() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** 提示信息的语气 */
private enum class MessageTone { Error }

/**
 * 表单下方的一行提示，错误态用品牌警示色并配一个实心圆点，
 * 不再依赖 emoji 或图标资源。
 */
@Composable
private fun MessageLine(text: String, tone: MessageTone) {
    val color = when (tone) {
        MessageTone.Error -> Danger
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = color
        )
    }
}

/**
 * 主按钮：全页唯一的实心强调按钮。
 * 按压时颜色加深并向内缩放 0.985，松开即恢复；加载中显示转圈并锁定点击。
 */
@Composable
private fun PrimaryAction(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val background = when {
        !enabled -> TextTertiary.copy(alpha = 0.35f)
        pressed -> ActionPressed
        else -> Brand
    }
    // 按下时轻微内缩，给出可感知的触觉反馈；同时禁用会让按压态失效
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.985f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "primary-action-press"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = Color.White
            )
        }
    }
}
