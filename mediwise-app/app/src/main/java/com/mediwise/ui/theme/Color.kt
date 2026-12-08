package com.mediwise.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 品牌色板 —— 对应小程序 app.wxss 中的 CSS 变量。
 * 蓝白卡通风格，固定色，不随系统动态取色变化。
 */

// 品牌主色
val Brand = Color(0xFF4A9DFF)
val BrandActive = Color(0xFF2B8AEE)
val BrandLight = Color(0xFF6DB8FF)
val BrandLighter = Color(0xFFA8DAFF)
val BrandDisabled = Color(0x594A9DFF)
val BrandTint = Color(0x144A9DFF)

// 语义色
val Success = Color(0xFF52D9A0)
val SuccessLight = Color(0xFF7EECC0)
val Warning = Color(0xFFFFB366)
val WarningLight = Color(0xFFFFCC8E)
val Danger = Color(0xFFFF6B6B)
val DangerLight = Color(0xFFFF8E8E)

// 背景与卡片
val AppBackground = Color(0xFFF0F7FF)
val CardBackground = Color(0xFFFFFFFF)
val BlurBackground = Color(0xEBF0F7FF)
val BlurBorder = Color(0x144A9DFF)

// 文字层级
val TextPrimary = Color(0xFF1A3A5C)
val TextSecondary = Color(0xFF3D5A80)
val TextTertiary = Color(0xFF8BA4C7)
val TextDisabled = Color(0xFFB8CBE0)

// 分割线
val AppBorder = Color(0x144A9DFF)

// 渐变
val HeroGradient = Brush.verticalGradient(
    colors = listOf(Brand, BrandLight, BrandLighter)
)
val AccentGradient = Brush.linearGradient(
    colors = listOf(Brand, BrandLight)
)
val SuccessGradient = Brush.linearGradient(
    colors = listOf(Success, SuccessLight)
)
val WarningGradient = Brush.linearGradient(
    colors = listOf(Warning, WarningLight)
)
val DangerGradient = Brush.linearGradient(
    colors = listOf(Danger, DangerLight)
)
