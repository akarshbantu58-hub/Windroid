package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.CheckStatus
import com.example.domain.model.LogLevel
import com.example.ui.WindroidUiState
import com.example.ui.components.AlertBanner
import com.example.ui.components.EngineConnectionBadge
import com.example.ui.components.FluentCard
import com.example.ui.components.LiquidGlassIndeterminateBar
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.MetricProgressBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.VmStateBadge
import com.example.ui.components.formatBytesHuman
import com.example.ui.theme.LocalWindroidColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    state: WindroidUiState,
    isWideScreen: Boolean,
    onStartVm: () -> Unit,
    onOpenVmControls: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onRequestNotificationPermission: () -> Unit = {},
    onGrantIsoFolder: () -> Unit = {},
    onRescanIsoFolder: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val host = state.hostInfo
    val usedRamMb = (host.totalRamMb - host.availRamMb).coerceAtLeast(0)
    val ramUsageFraction = if (host.totalRamMb > 0) usedRamMb.toFloat() / host.totalRamMb else 0f
    val usedStorageBytes = (host.totalStorageBytes - host.availStorageBytes).coerceAtLeast(0L)
    val storageUsageFraction = if (host.totalStorageBytes > 0L) {
        (usedStorageBytes.toDouble() / host.totalStorageBytes.toDouble()).toFloat()
    } else 0f

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_launcher_emblem_1796187282336),
                        contentDescription = stringResource(id = R.string.cd_app_emblem),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "WINDROID-11",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "QEMU x86_64 Companion Control",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshTelemetry,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh host telemetry"
                    )
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    Brush.linearGradient(listOf(semantic.glassRimTopLeft, semantic.glassRimBottomRight))
                ),
                shadowElevation = 12.dp
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_fluent_bloom_1796187283300),
                        contentDescription = stringResource(id = R.string.cd_fluent_backdrop),
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x99081022),
                                        Color(0xD9060B16)
                                    )
                                )
                            )
                    )
                    Column(modifier = Modifier.padding(20.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VmStateBadge(powerState = state.powerState)
                            EngineConnectionBadge(connectionState = state.connectionState)
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Windows 11 x64 Virtual Machine",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color(0xFFF8FAFC)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Target: q35 + OVMF UEFI + QEMU TCG (${if (host.isArm64Host) "ARM64 Host" else "Host"})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFCBD5E1)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onStartVm,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_start_vm_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start VM")
                            }
                            FilledTonalButton(
                                onClick = onOpenVmControls,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_vm_controls_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DesktopWindows,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("VM & ISO Setup")
                            }
                            OutlinedButton(
                                onClick = onOpenUpdates,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_updates_button")
                            ) {
                                Text("Updates & QEMU", color = Color(0xFFE2E8F0))
                            }
                            OutlinedButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = Color(0xFFE2E8F0)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Settings", color = Color(0xFFE2E8F0))
                            }
                        }
                    }
                }
            }
        }

        if (state.isDownloadingFirmware || state.isScanningFolder || state.isInspectingIso) {
            item {
                FluentCard(elevated = true, borderColor = MaterialTheme.colorScheme.primary) {
                    val progress = state.firmwareDownloadProgress
                    if (state.isDownloadingFirmware && progress?.fraction != null) {
                        LiquidGlassProgressBar(
                            label = progress.stage,
                            progress = progress.fraction,
                            detailText = if (progress.downloadedBytes > 0L) {
                                "${formatBytesHuman(progress.downloadedBytes)} / ${formatBytesHuman(progress.totalBytes)}"
                            } else null
                        )
                    } else {
                        LiquidGlassIndeterminateBar(
                            label = when {
                                state.isDownloadingFirmware -> progress?.stage ?: "Downloading EDK2 OVMF firmware..."
                                state.isInspectingIso -> "Inspecting Windows ISO boot headers..."
                                else -> "Scanning SAF folder for .iso images..."
                            }
                        )
                    }
                }
            }
        }

        if (state.lastErrorTitle != null && state.lastErrorDetail != null) {
            item {
                AlertBanner(
                    title = state.lastErrorTitle,
                    message = "${state.lastErrorDetail} ${state.lastErrorRemediation.orEmpty()}".trim(),
                    severity = CheckStatus.FAIL
                )
            }
        } else if (!state.engineProbe.isNativeEngineLinked) {
            item {
                AlertBanner(
                    title = "Native QEMU Engine Not Linked",
                    message = "This companion app validates host telemetry, ISO documents, settings, and input contracts, but cannot boot Windows until native QEMU/QubeVM JNI libraries and OVMF firmware are attached.",
                    severity = CheckStatus.WARN
                )
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Alerts & Automatic ISO Check",
                    subtitle = "Stay notified of VM errors, low RAM/storage, and .iso images found in your folder",
                    icon = Icons.Outlined.NotificationsActive
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = buildString {
                        append("Notifications: ")
                        append(if (state.notificationPermissionGranted) "Allowed" else "Permission needed")
                        append("  •  ISO Folder: ")
                        append(
                            if (state.hasFolderAccess) {
                                state.settings.isoFolderLabel.ifBlank { "Granted" }
                            } else {
                                "Not granted"
                            }
                        )
                        if (state.discoveredIsos.isNotEmpty()) {
                            append(" (${state.discoveredIsos.size} ISO found)")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.folderScanMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!state.notificationPermissionGranted) {
                        Button(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_enable_notifications_button")
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Enable Alerts")
                        }
                    }
                    FilledTonalButton(
                        onClick = onGrantIsoFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_grant_iso_folder_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.hasFolderAccess) "Change ISO Folder" else "Grant ISO Folder")
                    }
                    if (state.hasFolderAccess) {
                        OutlinedButton(
                            onClick = onRescanIsoFolder,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_rescan_iso_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Now")
                        }
                    }
                }
            }
        }

        item {
            if (isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    VmHardwareSpecCard(
                        state = state,
                        modifier = Modifier.weight(1f)
                    )
                    HostDeviceTelemetryCard(
                        state = state,
                        ramUsageFraction = ramUsageFraction,
                        usedRamMb = usedRamMb,
                        storageUsageFraction = storageUsageFraction,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    VmHardwareSpecCard(state = state)
                    HostDeviceTelemetryCard(
                        state = state,
                        ramUsageFraction = ramUsageFraction,
                        usedRamMb = usedRamMb,
                        storageUsageFraction = storageUsageFraction
                    )
                }
            }
        }

        item {
            FluentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = "Recent Activity & Diagnostics",
                        subtitle = "Latest timestamped events from VM pre-flight and host checks",
                        icon = Icons.Outlined.Terminal,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dashboard_diagnostics_button")
                    ) {
                        Text("Logs")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                val recent = state.logs.takeLast(5).reversed()
                if (recent.isEmpty()) {
                    Text(
                        text = "No activity events recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        recent.forEach { entry ->
                            val badgeColor = when (entry.level) {
                                LogLevel.INFO -> MaterialTheme.colorScheme.primary
                                LogLevel.WARN -> semantic.warning
                                LogLevel.ERROR -> semantic.error
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = entry.timestamp.substringBeforeLast('.'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "[${entry.level.badge}]",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VmHardwareSpecCard(
    state: WindroidUiState,
    modifier: Modifier = Modifier
) {
    FluentCard(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Guest VM Profile",
            subtitle = "Configured QEMU virtual hardware",
            icon = Icons.Outlined.Computer
        )
        Spacer(modifier = Modifier.height(14.dp))
        SpecRow(
            icon = Icons.Outlined.Memory,
            label = "Memory & CPU",
            value = "${state.settings.ramMb} MB RAM • ${state.settings.cpuCores} vCPU"
        )
        Spacer(modifier = Modifier.height(10.dp))
        SpecRow(
            icon = Icons.Outlined.Storage,
            label = "Virtual Hard Disk",
            value = "${state.settings.virtualDiskSizeGb} GB qcow2 (${state.settings.virtualDiskPath})"
        )
        Spacer(modifier = Modifier.height(10.dp))
        SpecRow(
            icon = Icons.Outlined.Album,
            label = "Installer ISO",
            value = if (state.isoResult.isSelected) {
                "${state.isoResult.displayName} (${formatBytesHuman(state.isoResult.sizeBytes)})"
            } else {
                "Not selected"
            }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = state.settings.bootPriority.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun HostDeviceTelemetryCard(
    state: WindroidUiState,
    ramUsageFraction: Float,
    usedRamMb: Int,
    storageUsageFraction: Float,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val host = state.hostInfo
    val ramColor = if (host.availRamMb < 1200) semantic.warning else MaterialTheme.colorScheme.primary
    val storageColor = if (host.availStorageGb < 6.0) semantic.error else semantic.success

    FluentCard(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Android Host Telemetry",
            subtitle = "${host.manufacturer} ${host.model} • Android ${host.androidRelease} (SDK ${host.sdkInt})",
            icon = Icons.Outlined.Memory
        )
        Spacer(modifier = Modifier.height(14.dp))
        MetricProgressBar(
            label = "Host RAM (${host.availRamMb} MB free)",
            valueText = "$usedRamMb / ${host.totalRamMb} MB",
            progress = ramUsageFraction,
            accentColor = ramColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        MetricProgressBar(
            label = String.format(Locale.US, "Internal Storage (%.2f GB free)", host.availStorageGb),
            valueText = "${formatBytesHuman(host.totalStorageBytes - host.availStorageBytes)} / ${formatBytesHuman(host.totalStorageBytes)}",
            progress = storageUsageFraction,
            accentColor = storageColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = state.validation.win11CompatibilitySummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SpecRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
