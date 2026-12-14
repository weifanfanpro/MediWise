package com.mediwise.ui.screen.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwise.data.model.AiChatSession
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private data class HistoryGroup(
    val title: String,
    val sessions: List<AiChatSession>
)

/**
 * DeepSeek 风格历史侧栏：搜索、时间分组、置顶；长按可重命名/删除；管理模式批量置顶/删除。
 */
@Composable
fun ChatHistoryDrawer(
    sessions: List<AiChatSession>,
    pinnedIds: Set<Long>,
    loading: Boolean,
    currentSessionId: Long?,
    onOpen: (Long) -> Unit,
    onPinOrUnpin: (Set<Long>) -> Unit,
    onDelete: (Set<Long>) -> Unit,
    onRename: (Long, String) -> Unit = { _, _ -> }
) {
    var query by remember { mutableStateOf("") }
    var managing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    // 长按：DeepSeek 风格贴边浮层菜单（重命名 / 置顶 / 多选 / 删除）
    var menuSessionId by remember { mutableStateOf<Long?>(null) }
    var pendingDeleteId by remember { mutableStateOf<Long?>(null) }
    var pendingDeleteTitle by remember { mutableStateOf("") }
    var renameSessionId by remember { mutableStateOf<Long?>(null) }
    var renameDraft by remember { mutableStateOf(TextFieldValue()) }

    // 管理模式下返回先退出选择，不直接关侧栏
    BackHandler(enabled = managing) {
        managing = false
        selected = emptySet()
    }

    val filtered by remember(sessions, query) {
        derivedStateOf {
            val q = query.trim()
            if (q.isEmpty()) sessions
            else sessions.filter { (it.title ?: "").contains(q, ignoreCase = true) }
        }
    }

    val groups by remember(filtered, pinnedIds) {
        derivedStateOf { groupSessions(filtered, pinnedIds) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F8FA))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (managing) {
            ManageHeader(
                onClose = {
                    managing = false
                    selected = emptySet()
                }
            )
        } else {
            SearchBar(
                value = query,
                onValueChange = { query = it }
            )
        }

        when {
            filtered.isEmpty() -> {
                if (!loading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (query.isBlank()) "还没有历史会话" else "没有匹配的会话",
                            color = TextSecondary
                        )
                    }
                } else {
                    // 首次静默等待，不展示转圈刷新动画
                    Spacer(Modifier.weight(1f))
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    groups.forEachIndexed { index, group ->
                        item(key = "h-${group.title}") {
                            if (index > 0) {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(color = AppBorder.copy(alpha = 0.6f))
                                Spacer(Modifier.height(10.dp))
                            }
                            GroupHeader(
                                title = group.title,
                                showManage = !managing && index == 0,
                                onManage = {
                                    managing = true
                                    selected = emptySet()
                                }
                            )
                        }
                        items(group.sessions, key = { it.id }) { session ->
                            val title = session.title?.takeIf { it.isNotBlank() } ?: "新对话"
                            val pinned = session.id in pinnedIds
                            HistoryRow(
                                title = title,
                                selected = session.id == currentSessionId || menuSessionId == session.id,
                                managing = managing,
                                checked = session.id in selected,
                                menuExpanded = menuSessionId == session.id,
                                pinned = pinned,
                                onClick = {
                                    if (managing) {
                                        selected = if (session.id in selected) {
                                            selected - session.id
                                        } else {
                                            selected + session.id
                                        }
                                    } else {
                                        onOpen(session.id)
                                    }
                                },
                                onLongClick = {
                                    if (!managing) menuSessionId = session.id
                                },
                                onDismissMenu = { menuSessionId = null },
                                onRename = {
                                    menuSessionId = null
                                    renameSessionId = session.id
                                    renameDraft = TextFieldValue(
                                        text = title,
                                        selection = TextRange(0, title.length)
                                    )
                                },
                                onPin = {
                                    menuSessionId = null
                                    onPinOrUnpin(setOf(session.id))
                                },
                                onMultiSelect = {
                                    menuSessionId = null
                                    managing = true
                                    selected = setOf(session.id)
                                },
                                onDelete = {
                                    menuSessionId = null
                                    pendingDeleteId = session.id
                                    pendingDeleteTitle = title
                                }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }

        if (managing) {
            ManageBottomBar(
                enabled = selected.isNotEmpty(),
                onPin = {
                    onPinOrUnpin(selected)
                    managing = false
                    selected = emptySet()
                },
                onDelete = {
                    onDelete(selected)
                    managing = false
                    selected = emptySet()
                }
            )
        }
    }

    if (renameSessionId != null) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
        AlertDialog(
            onDismissRequest = {
                renameSessionId = null
                renameDraft = TextFieldValue()
            },
            title = { Text("重命名对话") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = {
                        if (it.text.length <= 40) renameDraft = it
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .semantics { contentDescription = "会话标题" },
                    placeholder = { Text("输入新标题", color = TextTertiary) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val next = renameDraft.text.trim()
                            val id = renameSessionId
                            if (id != null && next.isNotEmpty()) {
                                onRename(id, next)
                                renameSessionId = null
                                renameDraft = TextFieldValue()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Brand,
                        cursorColor = Brand,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val next = renameDraft.text.trim()
                        val id = renameSessionId
                        if (id != null && next.isNotEmpty()) {
                            onRename(id, next)
                            renameSessionId = null
                            renameDraft = TextFieldValue()
                        }
                    },
                    enabled = renameDraft.text.trim().isNotEmpty()
                ) {
                    Text("确定", color = Brand)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        renameSessionId = null
                        renameDraft = TextFieldValue()
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }

    if (pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = {
                pendingDeleteId = null
                pendingDeleteTitle = ""
            },
            title = { Text("删除对话") },
            text = {
                Text("确定删除「$pendingDeleteTitle」？删除后无法恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteId?.let { onDelete(setOf(it)) }
                        pendingDeleteId = null
                        pendingDeleteTitle = ""
                    }
                ) {
                    Text("删除", color = Danger)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDeleteId = null
                        pendingDeleteTitle = ""
                    }
                ) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SearchBar(value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF3F5F7))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
            cursorBrush = SolidColor(Brand),
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "搜索对话" },
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text("搜索对话内容…", color = TextTertiary, fontSize = 15.sp)
                }
                inner()
            }
        )
    }
}

@Composable
private fun ManageHeader(onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "选择对话",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.semantics { contentDescription = "退出管理" }
        ) {
            Icon(Icons.Filled.Close, contentDescription = null, tint = TextSecondary)
        }
    }
}

@Composable
private fun GroupHeader(
    title: String,
    showManage: Boolean,
    onManage: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = TextTertiary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (showManage) {
            IconButton(
                onClick = onManage,
                modifier = Modifier
                    .size(36.dp)
                    .semantics { contentDescription = "管理会话" }
            ) {
                Icon(
                    Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    title: String,
    selected: Boolean,
    managing: Boolean,
    checked: Boolean,
    menuExpanded: Boolean = false,
    pinned: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onDismissMenu: () -> Unit = {},
    onRename: () -> Unit = {},
    onPin: () -> Unit = {},
    onMultiSelect: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (!managing && selected) BrandTint else Color.Transparent)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 10.dp, vertical = 12.dp)
                .semantics { contentDescription = title },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (managing) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .border(
                            width = 1.5.dp,
                            color = if (checked) Brand else TextTertiary.copy(alpha = 0.55f),
                            shape = CircleShape
                        )
                        .background(if (checked) Brand else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    if (checked) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        // DeepSeek 风格：贴条目的白底圆角浮层，含重命名 / 置顶 / 多选 / 删除
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
            offset = DpOffset(x = 56.dp, y = (-2).dp),
            modifier = Modifier.widthIn(min = 168.dp),
            containerColor = Color.White,
            shape = RoundedCornerShape(14.dp),
            tonalElevation = 0.dp,
            shadowElevation = 10.dp
        ) {
            SessionMenuItem(
                icon = Icons.Outlined.Edit,
                label = "重命名",
                onClick = onRename
            )
            SessionMenuItem(
                icon = Icons.Filled.PushPin,
                label = if (pinned) "取消置顶" else "置顶",
                onClick = onPin
            )
            SessionMenuItem(
                icon = Icons.AutoMirrored.Outlined.PlaylistAddCheck,
                label = "多选",
                onClick = onMultiSelect
            )
            SessionMenuItem(
                icon = Icons.Filled.DeleteOutline,
                label = "删除",
                danger = true,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun SessionMenuItem(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (danger) Danger else TextPrimary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ManageBottomBar(
    enabled: Boolean,
    onPin: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = AppBorder)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ManageAction(
            label = "置顶",
            icon = { Icon(Icons.Filled.Star, null, tint = if (enabled) Brand else TextTertiary) },
            enabled = enabled,
            onClick = onPin
        )
        ManageAction(
            label = "删除",
            icon = {
                Icon(
                    Icons.Filled.DeleteOutline,
                    null,
                    tint = if (enabled) Danger else TextTertiary
                )
            },
            enabled = enabled,
            onClick = onDelete,
            danger = true
        )
    }
}

@Composable
private fun ManageAction(
    label: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 8.dp)
            .semantics { contentDescription = label }
    ) {
        icon()
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                !enabled -> TextTertiary
                danger -> Danger
                else -> TextPrimary
            }
        )
    }
}

/** 置顶优先，其余按今天 / 7 天 / 30 天 / 年月分组。 */
private fun groupSessions(
    sessions: List<AiChatSession>,
    pinnedIds: Set<Long>
): List<HistoryGroup> {
    val pinned = sessions.filter { it.id in pinnedIds }
        .sortedByDescending { it.updatedAt ?: it.createdAt }
    val rest = sessions.filter { it.id !in pinnedIds }
        .sortedByDescending { it.updatedAt ?: it.createdAt }

    val today = LocalDate.now()
    val buckets = linkedMapOf<String, MutableList<AiChatSession>>()

    rest.forEach { session ->
        val day = parseSessionDate(session.updatedAt ?: session.createdAt)
        val key = when {
            day == null -> "更早"
            day == today -> "今天"
            ChronoUnit.DAYS.between(day, today) in 1..7 -> "7 天内"
            ChronoUnit.DAYS.between(day, today) in 8..30 -> "30 天内"
            else -> YearMonth.from(day).format(DateTimeFormatter.ofPattern("yyyy年M月"))
        }
        buckets.getOrPut(key) { mutableListOf() }.add(session)
    }

    val result = mutableListOf<HistoryGroup>()
    if (pinned.isNotEmpty()) {
        result += HistoryGroup("置顶", pinned)
    }
    buckets.forEach { (title, list) ->
        result += HistoryGroup(title, list)
    }
    // 无置顶时也要有一个可挂管理按钮的首组标题
    if (result.isEmpty() && sessions.isNotEmpty()) {
        result += HistoryGroup("全部", sessions)
    } else if (pinned.isEmpty() && result.isNotEmpty()) {
        // 首组标题旁展示管理入口；保持原标题
    }
    return result
}

private fun parseSessionDate(raw: String?): LocalDate? {
    if (raw.isNullOrBlank()) return null
    val normalized = raw.trim().replace(' ', 'T')
    return runCatching {
        LocalDateTime.parse(normalized.take(19)).toLocalDate()
    }.recoverCatching {
        LocalDate.parse(normalized.take(10))
    }.getOrNull()
}
