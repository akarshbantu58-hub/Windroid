package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.BootPriority
import com.example.domain.model.CheckStatus
import com.example.domain.model.DiscoveredIsoItem
import com.example.domain.model.LogLevel
import com.example.domain.model.VmPowerState
import com.example.ui.WindroidUiState
import com.example.ui.components.AlertBanner
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EngineConnectionBadge
import com.example.ui.components.FluentCard
import com.example.ui.components.InfoTipBanner
import com.example.ui.components.LiquidGlassIndeterminateBar
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.VmStateBadge
import com.example.ui.components.formatBytesHuman
import com.example.ui.theme.LocalWindroidColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualMachineScreen(
    state: WindroidUiState,
    onPickIso: () -> Unit,
    onClearIso: () -> Unit,
    onGrantIsoFolder: () -> Unit = {},
    onRescanIsoFolder: () -> Unit = {},
    onSelectDiscoveredIso: (DiscoveredIsoItem) -> Unit = {},
    onDownloadFirmware: () -> Unit = {},
    onOpenOnlineUpdates: () -> Unit = {},
    onStartVm: () -> Unit,
    onPauseVm: () -> Unit,
    onResumeVm: () -> Unit,
    onRestartVm: () -> Unit,
    onShutdownVm: () -> Unit,
    onBootPriorityChange: (BootPriority) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    var showShutdownDialog by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }
    var showClearIsoDialog by remember { mutableStateOf(false) }
    var showQemuArgs by remember { mutableStateOf(true) }

    if (showShutdownDialog) {
        ConfirmActionDialog(
            title = "Shut down virtual machine?",
            message = "This will stop any active VM session and reset power state to Stopped. Your persistent qcow2 disk and settings will be preserved.",
            confirmLabel = "Shut down",
            onConfirm = {
                showShutdownDialog = false
                onShutdownVm()
            },
            onDismiss = { showShutdownDialog = false }
        )
    }

    if (showRestartDialog) {
        ConfirmActionDialog(
            title = "Restart virtual machine?",
            message = "This sends a reset signal to the VM without erasing your virtual hard disk or settings.",
            confirmLabel = "Restart",
            onConfirm = {
                showRestartDialog = false
                onRestartVm()
            },
            onDismiss = { showRestartDialog = false }
        )
    }

    if (showClearIsoDialog) {
        ConfirmActionDialog(
            title = "Detach Windows ISO?",
            message = "This clears the selected optical ISO reference from the VM configuration. Your file on device storage is never deleted.",
            confirmLabel = "Detach ISO",
            isDestructive = false,
            onConfirm = {
                showClearIsoDialog = false
                onClearIso()
            },
            onDismiss = { showClearIsoDialog = false }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            FluentCard(elevated = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "VM Lifecycle & Power",
                        style = MaterialTheme.typography.titleLarge
                    )
                    VmStateBadge(powerState = state.powerState)
                }
                Spacer(modifier = Modifier.height(8.dp))
                EngineConnectionBadge(connectionState = state.connectionState)
                Spacer(modifier = Modifier.height(14.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onStartVm,
                        enabled = state.powerState != VmPowerState.RUNNING && state.powerState != VmPowerState.STARTING,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_start_button")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start")
                    }

                    FilledTonalButton(
                        onClick = onPauseVm,
                        enabled = state.powerState == VmPowerState.RUNNING,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_pause_button")
                    ) {
                        Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pause")
                    }

                    FilledTonalButton(
                        onClick = onResumeVm,
                        enabled = state.powerState == VmPowerState.PAUSED,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_resume_button")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume")
                    }

                    OutlinedButton(
                        onClick = { showRestartDialog = true },
                        enabled = state.powerState == VmPowerState.RUNNING || state.powerState == VmPowerState.PAUSED,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_restart_button")
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restart")
                    }

                    OutlinedButton(
                        onClick = { showShutdownDialog = true },
                        enabled = state.powerState != VmPowerState.STOPPED,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_shutdown_button")
                    ) {
                        Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shutdown")
                    }
                }

                if (state.lastErrorTitle != null && state.lastErrorDetail != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    AlertBanner(
                        title = state.lastErrorTitle,
                        message = "${state.lastErrorDetail}\n${state.lastErrorRemediation.orEmpty()}".trim(),
                        severity = CheckStatus.FAIL
                    )
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Windows x64 Installer ISO",
                    subtitle = "Attached via Android Storage Access Framework (zero-permission persistent read)",
                    icon = Icons.Outlined.Album
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (state.isInspectingIso) {
                    LiquidGlassIndeterminateBar(
                        label = "Inspecting ISO-9660 & El Torito headers..."
                    )
                } else if (state.isoResult.isSelected) {
                    val iso = state.isoResult
                    Text(
                        text = iso.displayName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Size: ${formatBytesHuman(iso.sizeBytes)} • Readable: ${if (iso.isReadable) "Yes" else "No"} • Persistable URI: ${if (iso.hasPersistablePermission) "Yes" else "Session Only"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ISO-9660: ${if (iso.hasIso9660Magic) "Valid (${iso.volumeId.ifBlank { "No Volume ID" }})" else "Missing"} • El Torito Boot Record: ${if (iso.hasElToritoBootCatalog) "Detected" else "Not Detected"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (iso.hasIso9660Magic && iso.hasElToritoBootCatalog) semantic.success else semantic.warning
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    InfoTipBanner(text = iso.statusMessage)
                } else {
                    InfoTipBanner(
                        text = "No Windows .iso image selected yet. Use the Android file picker below to attach a Windows x64 ISO without requesting broad storage permissions."
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPickIso,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_pick_iso_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isoResult.isSelected) "Change ISO" else "Select Windows ISO")
                    }
                    if (state.isoResult.isSelected) {
                        OutlinedButton(
                            onClick = { showClearIsoDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vm_clear_iso_button")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Detach")
                        }
                    }
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Automatic ISO Folder Scanner",
                    subtitle = "Grant persistent SAF folder access (e.g., Download) to auto-detect .iso images",
                    icon = Icons.Outlined.Search
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (state.hasFolderAccess) {
                        "Granted Folder: ${state.settings.isoFolderLabel.ifBlank { "Selected Storage Folder" }}"
                    } else {
                        "No folder permission granted yet. Tap below to choose your ISO downloads folder."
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
                    FilledTonalButton(
                        onClick = onGrantIsoFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vm_grant_iso_folder_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.hasFolderAccess) "Change Folder" else "Grant ISO Folder")
                    }
                    if (state.hasFolderAccess) {
                        OutlinedButton(
                            onClick = onRescanIsoFolder,
                            enabled = !state.isScanningFolder,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vm_rescan_folder_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan Now")
                        }
                    }
                }
                if (state.isScanningFolder) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LiquidGlassIndeterminateBar(
                        label = "Scanning folder for .iso files..."
                    )
                } else if (state.discoveredIsos.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = semantic.cardBorder)
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.discoveredIsos.forEachIndexed { idx, item ->
                            val isActive = state.isoResult.uriString == item.uriString
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${item.folderLabel} • ${formatBytesHuman(item.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { onSelectDiscoveredIso(item) },
                                    enabled = !isActive,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("vm_use_discovered_iso_$idx")
                                ) {
                                    Text(if (isActive) "Attached" else "Use ISO")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Virtual Disk & UEFI Boot Order",
                    subtitle = "Persistent virtual storage is never silently wiped on restart",
                    icon = Icons.Outlined.Storage
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Primary Disk: ${state.settings.virtualDiskPath} (${state.settings.virtualDiskSizeGb} GB qcow2 on AHCI port 0)",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "UEFI Firmware: OVMF_CODE.fd (pflash RO) + per-VM OVMF_VARS.fd (pflash RW)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                BootPriority.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = state.settings.bootPriority == option,
                            onClick = { onBootPriorityChange(option) },
                            modifier = Modifier.testTag("boot_priority_${option.name.lowercase()}")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(option.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                option.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "QEMU Engine & Offline Firmware Cache",
                    subtitle = "Once cached in app storage & APK native libs, VM boots completely offline",
                    icon = Icons.Outlined.CloudDownload
                )
                Spacer(modifier = Modifier.height(10.dp))
                val qemuBundled = state.engineProbe.qemuBinaryPath != null
                Text(
                    text = "QEMU ARM64 Engine: ${if (qemuBundled) "Bundled in APK (Offline Ready)" else "Not bundled in this APK"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (qemuBundled) semantic.success else semantic.warning
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "UEFI Firmware (OVMF): ${if (state.firmwareCachedOffline) "Cached Offline" else "Not Cached Yet"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.firmwareCachedOffline) semantic.success else semantic.warning
                )
                if (!qemuBundled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Android 16 SELinux blocks executing binaries downloaded into app storage at runtime. Build via GitHub Actions to bundle libqemu-system-x86_64.so into nativeLibraryDir for full offline execution.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.firmwareCacheMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (state.isDownloadingFirmware) {
                    val progress = state.firmwareDownloadProgress
                    val frac = progress?.fraction
                    val detail = progress?.let { p ->
                        if (p.downloadedBytes > 0L) {
                            buildString {
                                append(formatBytesHuman(p.downloadedBytes))
                                if (p.totalBytes > 0L) {
                                    append(" / ")
                                    append(formatBytesHuman(p.totalBytes))
                                }
                                if (p.bytesPerSec > 0L) {
                                    append(" • ")
                                    append(formatBytesHuman(p.bytesPerSec))
                                    append("/s")
                                }
                            }
                        } else null
                    }
                    if (frac != null) {
                        LiquidGlassProgressBar(
                            label = progress.stage,
                            progress = frac,
                            detailText = detail,
                            modifier = Modifier.testTag("vm_firmware_progress_bar")
                        )
                    } else {
                        LiquidGlassIndeterminateBar(
                            label = progress?.stage ?: "Caching UEFI firmware for offline use...",
                            detailText = detail
                        )
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onDownloadFirmware,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vm_download_firmware_button")
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.firmwareCachedOffline) "Verify Offline Firmware" else "Download UEFI Firmware")
                        }
                        OutlinedButton(
                            onClick = onOpenOnlineUpdates,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vm_open_online_updates_button")
                        ) {
                            Text("Online QEMU Updates")
                        }
                    }
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Pre-flight Readiness Checks",
                    subtitle = "Real validation against host hardware, ISO readability, and engine bridge",
                    icon = Icons.Outlined.CheckCircle
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.preflightChecks.forEach { check ->
                        val (icon, color) = when (check.status) {
                            CheckStatus.PASS -> Icons.Outlined.CheckCircle to semantic.success
                            CheckStatus.WARN -> Icons.Outlined.WarningAmber to semantic.warning
                            CheckStatus.FAIL -> Icons.Outlined.ErrorOutline to semantic.error
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(check.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    check.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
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
                        title = "Planned QEMU CLI & Diagnostic Output",
                        subtitle = "Exact command generated for the native QEMU/QubeVM bridge",
                        icon = Icons.Outlined.Code,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showQemuArgs = !showQemuArgs }) {
                        Text(if (showQemuArgs) "Hide CLI" else "Show CLI")
                    }
                }
                AnimatedVisibility(visible = showQemuArgs) {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Text(
                                text = state.plannedQemuCommand.joinToString(" "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = semantic.cardBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Boot & Engine Output", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(8.dp))
                val vmLogs = state.logs.takeLast(8).reversed()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vmLogs.forEach { entry ->
                        val color = when (entry.level) {
                            LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                            LogLevel.WARN -> semantic.warning
                            LogLevel.ERROR -> semantic.error
                        }
                        Text(
                            text = "[${entry.timestamp}] [${entry.source}] ${entry.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = color
                        )
                    }
                }
            }
        }
    }
}
