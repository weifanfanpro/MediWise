package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mediwise.common.MediaUrls
import com.mediwise.data.model.MedicineRecipient
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.CardBackground
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/** 家人头像：与家庭关怀页一致的 BrandTint 圆形底 + 首字兜底。 */
@Composable
fun RecipientAvatar(
    label: String,
    avatarUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    isSelf: Boolean = false
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(BrandTint),
        contentAlignment = Alignment.Center
    ) {
        val resolved = if (isSelf) null else MediaUrls.resolve(avatarUrl)
        if (resolved != null) {
            AsyncImage(
                model = resolved,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else if (isSelf) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = Brand,
                modifier = Modifier.size(size * 0.6f)
            )
        } else {
            Text(
                text = label.take(1).ifEmpty { "家" },
                style = if (size >= 30.dp) MaterialTheme.typography.titleSmall
                    else MaterialTheme.typography.labelMedium,
                color = Brand,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** 扫描 / 手动加药时的接收人选择卡片，默认选择「我自己」。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicineRecipientSelector(
    recipients: List<MedicineRecipient>,
    selectedUserId: String?,
    onSelect: (MedicineRecipient) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = recipients.firstOrNull { it.userId == selectedUserId } ?: MedicineRecipient(null, "我自己")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CardBackground)
            .border(1.dp, AppBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "添加到谁的药箱",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "仅本次添加",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recipients.forEach { option ->
                val active = option.userId == selected.userId
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (active) BrandTint else AppBackground)
                        .border(
                            1.dp,
                            if (active) Brand.copy(alpha = 0.55f) else AppBorder,
                            RoundedCornerShape(20.dp)
                        )
                        .clickable { onSelect(option) }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                        .semantics { contentDescription = "添加到${option.label}的药箱" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RecipientAvatar(
                        label = option.label,
                        avatarUrl = option.avatarUrl,
                        size = 20.dp,
                        isSelf = option.userId == null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) Brand else TextSecondary,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (selected.userId == null) {
                if (recipients.size <= 1) "保存到我自己的药箱；绑定家人后也可直接添加到对方药箱"
                else "保存到我自己的药箱"
            } else {
                "保存后直接加入「${selected.label}」的药箱，不影响我的药箱"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (selected.userId == null) TextTertiary else Brand
        )
    }
}

/** 家人数据查看提示卡：头像 + 名称 + 品牌蓝标签，与全站浅色卡片风格一致。 */
@Composable
fun FamilyScopeBanner(
    ownerLabel: String,
    ownerAvatarUrl: String? = null,
    hint: String = "仅查看，不会修改或替对方打卡",
    tag: String = "仅查看",
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardBackground)
            .border(1.dp, AppBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RecipientAvatar(
            label = ownerLabel,
            avatarUrl = ownerAvatarUrl,
            size = 38.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ownerLabel,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Spacer(Modifier.width(8.dp))
        PillTag(text = tag, color = Brand)
    }
}
