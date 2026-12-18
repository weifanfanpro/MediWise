package com.mediwise.ui.screen.help

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

private data class FaqItem(val question: String, val answer: String)

private val faqs = listOf(
    FaqItem(
        "如何添加药品？",
        "进入「我的」→「我的药品」，点击右下角「添加药品」，填写药品名称与用法用量即可。开启「记录余量」后，每次打卡会自动扣减数量。"
    ),
    FaqItem(
        "提醒为什么没有通知？",
        "当前 Android 版本的提醒以应用内记录为主。本地通知推送将在后续版本开放，届时需在系统设置中允许通知权限。"
    ),
    FaqItem(
        "漏服了怎么办？",
        "可在「我的」→「漏服统计」中查看漏服记录。是否补服请务必咨询医生或药师，不要自行加量。"
    ),
    FaqItem(
        "积分怎么获得？",
        "每次完成服药打卡可获得 1 积分，新用户注册赠送 1000 积分。积分可在「积分商城」兑换商品。"
    ),
    FaqItem(
        "如何绑定家人？",
        "进入「我的」→「家庭关怀」，把你的「我的账号」告诉家人，对方输入该账号即可绑定。绑定后可在对方药箱中代为添加药品，待你确认后加入药箱。"
    ),
    FaqItem(
        "AI 咨询可靠吗？",
        "AI 助手提供通用用药知识和参考建议，不能替代医生的诊断与处方。如有严重症状请及时就医。"
    )
)

/** 帮助中心。对应小程序 pages/help。 */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    var expanded by remember { mutableIntStateOf(-1) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(
            title = "帮助中心",
            trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
        )

        SectionTitle(text = "常见问题")
        Spacer(Modifier.height(8.dp))

        faqs.forEachIndexed { index, faq ->
            AppCard(
                modifier = Modifier.clickable {
                    expanded = if (expanded == index) -1 else index
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = faq.question,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (expanded == index) "−" else "＋",
                        style = MaterialTheme.typography.titleMedium,
                        color = Brand
                    )
                }
                if (expanded == index) {
                    Spacer(Modifier.height(10.dp))
                    ThinDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = faq.answer,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle(text = "用药安全提示")
        Spacer(Modifier.height(8.dp))

        AppCard {
            Column {
                listOf(
                    "严格遵医嘱用药，不要自行增减剂量",
                    "服药前确认药品名称、剂量与有效期",
                    "出现过敏或不良反应请立即停药并就医",
                    "多种药物同服前咨询医生或药师"
                ).forEach { tip ->
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(6.dp)
                                .background(Brand, RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = tip,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}
