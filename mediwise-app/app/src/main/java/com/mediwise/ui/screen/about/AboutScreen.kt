package com.mediwise.ui.screen.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwise.BuildConfig
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/** 关于我们。对应小程序 pages/about。 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(
            title = "关于",
            trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
        )

        // 品牌卡片
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AccentGradient, RoundedCornerShape(20.dp))
                .padding(vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("药", fontSize = 34.sp, color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "智药助理",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "MediWise",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "版本 ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.75f)
            )
        }

        Spacer(Modifier.height(16.dp))

        AppCard {
            InfoRow("应用名称", "智药助理")
            ThinDivider(Modifier.padding(vertical = 10.dp))
            InfoRow("英文名称", "MediWise")
            ThinDivider(Modifier.padding(vertical = 10.dp))
            InfoRow("版本号", BuildConfig.VERSION_NAME)
            ThinDivider(Modifier.padding(vertical = 10.dp))
            InfoRow("包名", BuildConfig.APPLICATION_ID)
        }

        Spacer(Modifier.height(16.dp))
        SectionTitle(text = "产品定位")
        Spacer(Modifier.height(8.dp))

        AppCard {
            Text(
                text = "一款智能用药提醒应用，帮助用户管理家庭药品、定时服药，并提供 AI 用药助手、积分商城等功能。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            FeatureItem("药品管理", "添加、编辑家庭药品，记录余量")
            FeatureItem("智能提醒", "定时服药提醒，支持多种重复模式")
            FeatureItem("AI 用药助手", "智能问答，提供用药建议")
            FeatureItem("家庭关怀", "绑定家人，远程查看服药情况")
            FeatureItem("积分商城", "服药打卡获取积分，兑换健康好物")
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "本应用提供的健康信息仅供参考，不构成医疗建议。请遵医嘱用药。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun FeatureItem(title: String, desc: String) {
    Row(modifier = Modifier.padding(vertical = 5.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .background(
                    com.mediwise.ui.theme.Brand,
                    RoundedCornerShape(3.dp)
                )
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(desc, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
    }
}
