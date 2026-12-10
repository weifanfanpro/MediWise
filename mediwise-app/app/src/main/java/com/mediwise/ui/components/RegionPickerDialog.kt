package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mediwise.data.local.ChinaRegionData
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 省 / 市 / 区三级滚轮选择。数据来自固定行政区划表，不可手输。
 */
@Composable
fun RegionPickerDialog(
    initialRegion: String = "",
    onDismiss: () -> Unit,
    onConfirm: (ChinaRegionData.Selection) -> Unit
) {
    val context = LocalContext.current
    val provinces = remember { ChinaRegionData.provinces(context) }
    val parsed = remember(initialRegion) { ChinaRegionData.parse(context, initialRegion) }

    var provinceIndex by remember {
        mutableIntStateOf(
            provinces.indexOf(parsed?.province).takeIf { it >= 0 } ?: 0
        )
    }
    val province = provinces.getOrElse(provinceIndex) { provinces.firstOrNull().orEmpty() }
    val cities = remember(province) { ChinaRegionData.cities(context, province) }
    var cityIndex by remember(province) {
        mutableIntStateOf(
            cities.indexOf(parsed?.city).takeIf { it >= 0 && province == parsed?.province } ?: 0
        )
    }
    val city = cities.getOrElse(cityIndex) { cities.firstOrNull().orEmpty() }
    val districts = remember(province, city) { ChinaRegionData.districts(context, province, city) }
    var districtIndex by remember(province, city) {
        mutableIntStateOf(
            districts.indexOf(parsed?.district)
                .takeIf { it >= 0 && province == parsed?.province && city == parsed?.city }
                ?: 0
        )
    }

    // 省/市变化时校正下级索引，避免越界
    LaunchedEffect(cities) {
        if (cityIndex !in cities.indices) cityIndex = 0
    }
    LaunchedEffect(districts) {
        if (districtIndex !in districts.indices) districtIndex = 0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.White,
        title = {
            Text("选择省市区", fontWeight = FontWeight.Bold, color = TextPrimary)
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RegionWheelColumn(
                        values = provinces,
                        selectedIndex = provinceIndex.coerceIn(0, (provinces.size - 1).coerceAtLeast(0)),
                        onSelected = { provinceIndex = it },
                        modifier = Modifier.weight(1f)
                    )
                    RegionWheelColumn(
                        values = cities,
                        selectedIndex = cityIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0)),
                        onSelected = { cityIndex = it },
                        modifier = Modifier.weight(1f)
                    )
                    RegionWheelColumn(
                        values = districts,
                        selectedIndex = districtIndex.coerceIn(0, (districts.size - 1).coerceAtLeast(0)),
                        onSelected = { districtIndex = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                val preview = ChinaRegionData.Selection(
                    province = province,
                    city = city,
                    district = districts.getOrElse(districtIndex) { districts.firstOrNull().orEmpty() }
                ).display()
                Text(
                    text = preview.ifBlank { "请选择" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val p = provinces.getOrNull(provinceIndex) ?: return@TextButton
                    val c = ChinaRegionData.cities(context, p).getOrNull(cityIndex) ?: return@TextButton
                    val d = ChinaRegionData.districts(context, p, c)
                        .getOrNull(districtIndex) ?: return@TextButton
                    onConfirm(ChinaRegionData.Selection(p, c, d))
                }
            ) {
                Text("确定", color = Brand, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextTertiary)
            }
        }
    )
}

@Composable
private fun RegionWheelColumn(
    values: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (values.isEmpty()) {
        Box(
            modifier = modifier
                .height(108.dp)
                .padding(horizontal = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Text("—", color = TextTertiary)
        }
        return
    }

    val itemHeight = 36.dp
    val visibleCount = 3
    val safeIndex = selectedIndex.coerceIn(0, values.lastIndex)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }

    LaunchedEffect(values, safeIndex) {
        listState.scrollToItem(safeIndex)
    }

    LaunchedEffect(listState, values) {
        snapshotFlow {
            val offset = listState.firstVisibleItemScrollOffset
            val idx = listState.firstVisibleItemIndex + if (offset > itemPx / 2) 1 else 0
            idx.coerceIn(0, values.lastIndex)
        }
            .distinctUntilChanged()
            .collect { onSelected(it) }
    }

    Box(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .height(itemHeight * visibleCount)
            .clip(RoundedCornerShape(12.dp))
            .background(BrandTint)
            .border(1.dp, AppBorder, RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(itemHeight)
                .background(Brand.copy(alpha = 0.12f))
                .border(1.dp, Brand.copy(alpha = 0.25f))
        )
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight),
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight * visibleCount),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(values.size) { index ->
                val selected = index == safeIndex
                Text(
                    text = values[index],
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable {
                            scope.launch { listState.animateScrollToItem(index) }
                            onSelected(index)
                        }
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) Brand else TextTertiary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent))
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f)))
                )
        )
    }
}
