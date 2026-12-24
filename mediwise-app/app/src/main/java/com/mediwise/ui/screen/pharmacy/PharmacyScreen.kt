package com.mediwise.ui.screen.pharmacy

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.Pharmacy
import com.mediwise.data.repository.PharmacyRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.MapChooserDialog
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class PharmacyUiState(
    val loading: Boolean = false,
    val pharmacies: List<Pharmacy> = emptyList(),
    val error: String? = null,
    val located: Boolean = false,
    val unauthorized: Boolean = false
)

class PharmacyViewModel(private val repository: PharmacyRepository) : ViewModel() {

    private val _state = MutableStateFlow(PharmacyUiState())
    val state: StateFlow<PharmacyUiState> = _state.asStateFlow()

    fun load(lat: Double, lng: Double) {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = repository.nearby(lat, lng)
                _state.update {
                    it.copy(loading = false, pharmacies = list, located = true)
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        located = true,
                        error = e.toUserMessage(ErrorMessageConstants.QUERY_FAILED)
                    )
                }
            }
        }
    }

    fun onPermissionDenied() {
        _state.update { it.copy(loading = false, located = false, error = "未授予定位权限，无法查找附近药店") }
    }
}

/**
 * 附近药店：点击条目弹出地图选择（百度 / 高德），未安装则引导下载。
 */
@Composable
fun PharmacyScreen(
    viewModel: PharmacyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var chooserPharmacy by remember { mutableStateOf<Pharmacy?>(null) }

    fun fetchLocation() {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        try {
            val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
            val last: Location? =
                lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (last != null) {
                viewModel.load(last.latitude, last.longitude)
            } else {
                viewModel.load(39.9042, 116.4074)
            }
        } catch (e: SecurityException) {
            viewModel.onPermissionDenied()
        } catch (e: Exception) {
            viewModel.load(39.9042, 116.4074)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) fetchLocation() else viewModel.onPermissionDenied()
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            fetchLocation()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        if (state.loading) {
            LoadingBox()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AppHeader(
                        title = "附近药店",
                        subtitle = "点击药店选择百度 / 高德打开",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                if (state.error != null && state.pharmacies.isEmpty()) {
                    item {
                        AppCard {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = state.error!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Danger,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                                Button(
                                    onClick = {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.ACCESS_FINE_LOCATION
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                                ) { Text("重新授权定位") }
                            }
                        }
                    }
                }

                if (state.located) {
                    item { SectionTitle(text = "找到 ${state.pharmacies.size} 家") }
                }

                if (state.pharmacies.isEmpty() && state.error == null && state.located) {
                    item { AppCard { EmptyState(text = "附近暂无药店数据", hint = "请稍后重试或扩大搜索范围") } }
                } else {
                    items(state.pharmacies) { pharmacy ->
                        PharmacyCard(
                            pharmacy = pharmacy,
                            onClick = { chooserPharmacy = pharmacy }
                        )
                    }
                }
            }
        }

        chooserPharmacy?.let { pharmacy ->
            MapChooserDialog(
                pharmacy = pharmacy,
                onDismiss = { chooserPharmacy = null }
            )
        }
    }
}

@Composable
private fun PharmacyCard(
    pharmacy: Pharmacy,
    onClick: () -> Unit
) {
    AppCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .semantics { contentDescription = "打开地图选择：${pharmacy.name ?: "药店"}" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(BrandTint, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("药", style = MaterialTheme.typography.titleSmall, color = Brand, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pharmacy.name ?: "未知药店",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = pharmacy.address ?: "地址未知",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    maxLines = 2
                )
                if (!pharmacy.telephone.isNullOrEmpty()) {
                    Text(
                        text = pharmacy.telephone,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
            pharmacy.distance?.let { d ->
                PillTag(
                    text = if (d >= 1000) {
                        String.format(Locale.CHINA, "%.1fkm", d / 1000)
                    } else {
                        String.format(Locale.CHINA, "%.0fm", d)
                    },
                    color = Brand
                )
                Spacer(Modifier.size(4.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Brand,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
