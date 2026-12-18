package com.mediwise.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 咨询页 Design Token：只收敛间距/圆角/阴影，不改动现有品牌蓝与页面设计语言。
 */
object ChatTokens {
    object Spacing {
        val xs = 4.dp
        val sm = 8.dp
        val md = 12.dp
        val lg = 16.dp
        val xl = 20.dp
    }

    object Radius {
        val chip = 999.dp
        val small = 12.dp
        val medium = 16.dp
        val card = 22.dp
        val sheet = 26.dp
    }

    object Elevation {
        val card = 10.dp
        val strong = 12.dp
    }
}
