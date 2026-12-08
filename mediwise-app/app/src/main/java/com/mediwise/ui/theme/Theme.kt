package com.mediwise.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * 圆角体系 —— 由小程序 rpx 换算（sm 14rpx / md 18rpx / lg 24rpx / xl 30rpx / 卡片 28rpx）。
 */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(7.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(15.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val MediWiseColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = BrandTint,
    onPrimaryContainer = BrandActive,
    secondary = BrandLight,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    tertiary = Success,
    onTertiary = androidx.compose.ui.graphics.Color.White,
    background = AppBackground,
    onBackground = TextPrimary,
    surface = CardBackground,
    onSurface = TextPrimary,
    surfaceVariant = AppBackground,
    onSurfaceVariant = TextSecondary,
    outline = AppBorder,
    outlineVariant = AppBorder,
    error = Danger,
    onError = androidx.compose.ui.graphics.Color.White
)

/**
 * 应用主题：固定蓝白品牌色，无条件跟随系统深浅色（小程序端已移除深色模式）。
 */
@Composable
fun MediWiseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MediWiseColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
