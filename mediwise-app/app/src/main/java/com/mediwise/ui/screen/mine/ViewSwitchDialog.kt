package com.mediwise.ui.screen.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mediwise.data.model.FamilyRelation
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary

/** 视角选项：本人 + 每位家人。 */
data class ViewOption(val userId: String, val label: String, val isSelf: Boolean)

/** 由「自己 id + 家庭关系」构造视角列表。 */
fun buildViewOptions(selfId: String, relations: List<FamilyRelation>): List<ViewOption> {
    val list = mutableListOf(ViewOption(selfId, "我自己", true))
    relations.forEach { r ->
        val other = if (r.ownerUserId == selfId) r.memberUserId else r.ownerUserId
        if (!other.isNullOrEmpty() && other != selfId) {
            val name = r.nickName?.takeIf { it.isNotBlank() } ?: "家人"
            list.add(ViewOption(other, name, false))
        }
    }
    return list
}

/**
 * 家庭代看视角切换对话框。
 *
 * 对应小程序的「切换视角」：选中家人后，首页/记录/余量等页面展示该家人的数据。
 */
@Composable
fun ViewSwitchDialog(
    options: List<ViewOption>,
    currentUserId: String?,
    onSelect: (ViewOption) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.White,
        title = {
            Text(
                text = "切换查看视角",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Text(
                    text = "选择要查看的家人，相关页面将展示对方的用药数据",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                Spacer(Modifier.height(12.dp))
                options.forEach { option ->
                    ViewOptionRow(
                        option = option,
                        selected = option.userId == currentUserId ||
                            (currentUserId == null && option.isSelf),
                        onClick = { onSelect(option) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextTertiary) }
        }
    )
}

@Composable
private fun ViewOptionRow(
    option: ViewOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (selected) Brand.copy(alpha = 0.08f) else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .then(
                    if (option.isSelf) {
                        Modifier.background(AccentGradient, CircleShape)
                    } else {
                        Modifier.background(Brand.copy(alpha = 0.12f), CircleShape)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = option.label.take(1),
                style = MaterialTheme.typography.labelMedium,
                color = if (option.isSelf) Color.White else Brand,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (option.isSelf) {
                Text(
                    text = "默认视角",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
        }
        if (selected) {
            Text(
                text = "✓",
                style = MaterialTheme.typography.titleMedium,
                color = Brand,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
