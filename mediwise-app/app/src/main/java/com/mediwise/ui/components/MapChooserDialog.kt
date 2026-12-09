package com.mediwise.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mediwise.common.MapAppHelper
import com.mediwise.data.model.Pharmacy
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/**
 * 选择地图 App 弹窗（对齐原小程序：百度 / 高德，未安装则引导下载）。
 */
@Composable
fun MapChooserDialog(
    pharmacy: Pharmacy,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var downloadVendor by remember { mutableStateOf<MapAppHelper.Vendor?>(null) }

    if (downloadVendor != null) {
        val vendor = downloadVendor!!
        AlertDialog(
            onDismissRequest = { downloadVendor = null },
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    "未安装${vendor.label}",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    "需要安装${vendor.label}才能打开药店位置，是否前往下载？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    MapAppHelper.openDownload(context, vendor)
                    downloadVendor = null
                    onDismiss()
                }) {
                    Text("去下载", color = Brand, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadVendor = null }) {
                    Text("取消", color = TextTertiary)
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text("打开地图", fontWeight = FontWeight.Bold, color = TextPrimary)
        },
        text = {
            Column {
                Text(
                    text = pharmacy.name ?: "药店",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                if (!pharmacy.address.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pharmacy.address,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "请选择地图应用",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                MapAppHelper.Vendor.entries.forEach { vendor ->
                    val installed = MapAppHelper.isInstalled(context, vendor.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val ok = MapAppHelper.openInMap(context, pharmacy, vendor)
                                if (ok) {
                                    onDismiss()
                                } else {
                                    downloadVendor = vendor
                                }
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (installed) Icons.Filled.Map else Icons.Filled.Download,
                            contentDescription = null,
                            tint = Brand,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vendor.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (installed) "已安装，点击打开" else "未安装，点击下载",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextTertiary)
            }
        }
    )
}
