package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.BootPriority
import com.example.domain.model.CheckStatus
import com.example.domain.model.DisplayResolution
import com.example.domain.model.ScreenScalingMode
import com.example.domain.model.ThemeMode
import com.example.domain.model.TouchInputMode
import com.example.ui.WindroidUiState
import com.example.ui.components.AlertBanner
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.FluentCard
import com.example.ui.components.SectionHeader
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: WindroidUiState,
    onThemeChange: (ThemeMode) -> Unit,
    onRamChange: (Int) -> Unit,
    onCpuCoresChange: (Int) -> Unit,
    onDiskSizeChange: (Int) -> Unit,
    onResolutionChange: (DisplayResolution) -> Unit,
    onScalingChange: (ScreenScalingMode) -> Unit,
    onShowFunctionKeysChange: (Boolean) -> Unit,
    onStickyModifiersChange: (Boolean) -> Unit,
    onKeyboardHapticsChange: (Boolean) -> Unit,
    onTouchInputModeChange: (TouchInputMode) -> Unit,
    onTapToClickChange: (Boolean) -> Unit,
    onPointerSensitivityChange: (Float) -> Unit,
    onBootPriorityChange: (BootPriority) -> Unit,
    onNotificationsEnabledChange: (Boolean) -> Unit = {},
    onAutoScanIsoChange: (Boolean) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onGrantIsoFolder: () -> Unit = {},
    onRescanIsoFolder: () -> Unit = {},
    onClearIsoFolder: () -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = state.settings
    val host = state.hostInfo
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        ConfirmActionDialog(
            title = "Reset settings to defaults?",
            message = "Compute, display, and input preferences will return to safe defaults (1024 MB RAM, 2 vCPU, Dark theme). Your virtual hard disk path and selected ISO are preserved.",
            confirmLabel = "Reset",
            onConfirm = {
                showResetDialog = false
                onResetDefaults()
            },
            onDismiss = { showResetDialog = false }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Compute: RAM & CPU
        item {
            FluentCard {
                SectionHeader(
                    title = "Memory & CPU Allocation",
                    subtitle = "Validated against host RAM (${host.availRamMb} MB free / ${host.totalRamMb} MB total)",
                    icon = Icons.Outlined.Memory
                )
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Guest RAM: ${settings.ramMb} MB (Safe host limit: ${host.safeMaxGuestRamMb} MB)",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.ramMb.toFloat(),
                    onValueChange = { raw ->
                        val stepped = ((raw / 128f).roundToInt() * 128).coerceIn(512, 4096)
                        onRamChange(stepped)
                    },
                    valueRange = 512f..4096f,
                    modifier = Modifier.testTag("settings_ram_slider")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(512, 1024, 1536, 2048, 4096).forEach { preset ->
                        FilterChip(
                            selected = settings.ramMb == preset,
                            onClick = { onRamChange(preset) },
                            label = { Text("$preset MB") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                state.validation.ramWarning?.let { warning ->
                    Spacer(modifier = Modifier.height(10.dp))
                    AlertBanner(
                        title = "Memory Allocation Notice",
                        message = warning,
                        severity = if (settings.ramMb > host.availRamMb) CheckStatus.FAIL else CheckStatus.WARN
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Guest CPU Cores: ${settings.cpuCores} vCPU (Host cores: ${host.hostCpuCores})",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1, 2, 4, 6, 8).forEach { count ->
                        FilterChip(
                            selected = settings.cpuCores == count,
                            onClick = { onCpuCoresChange(count) },
                            label = { Text("$count vCPU") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_cpu_$count")
                        )
                    }
                }
                state.validation.cpuWarning?.let { warning ->
                    Spacer(modifier = Modifier.height(10.dp))
                    AlertBanner(
                        title = "CPU Core Notice",
                        message = warning,
                        severity = CheckStatus.WARN
                    )
                }
            }
        }

        // Storage & Boot
        item {
            FluentCard {
                SectionHeader(
                    title = "Virtual Storage & Boot",
                    subtitle = String.format(Locale.US, "Host free space: %.2f GB", host.availStorageGb),
                    icon = Icons.Outlined.Storage
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Virtual Disk Max Capacity: ${settings.virtualDiskSizeGb} GB (qcow2 thin-provisioned)",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.virtualDiskSizeGb.toFloat(),
                    onValueChange = { raw ->
                        val stepped = ((raw / 8f).roundToInt() * 8).coerceIn(16, 128)
                        onDiskSizeChange(stepped)
                    },
                    valueRange = 16f..128f,
                    modifier = Modifier.testTag("settings_disk_slider")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(16, 32, 64, 128).forEach { gb ->
                        FilterChip(
                            selected = settings.virtualDiskSizeGb == gb,
                            onClick = { onDiskSizeChange(gb) },
                            label = { Text("$gb GB") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                state.validation.diskWarning?.let { warning ->
                    Spacer(modifier = Modifier.height(10.dp))
                    AlertBanner(
                        title = "Storage Constraint",
                        message = warning,
                        severity = if (host.availStorageGb < 4.0) CheckStatus.FAIL else CheckStatus.WARN
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Boot Priority", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BootPriority.entries.forEach { priority ->
                        FilterChip(
                            selected = settings.bootPriority == priority,
                            onClick = { onBootPriorityChange(priority) },
                            label = { Text(priority.label) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }

        // Display & Scaling
        item {
            FluentCard {
                SectionHeader(
                    title = "Display & Scaling",
                    subtitle = "Guest framebuffer resolution and aspect handling",
                    icon = Icons.Outlined.DesktopWindows
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Target Guest Resolution", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DisplayResolution.entries.forEach { res ->
                        FilterChip(
                            selected = settings.displayResolution == res,
                            onClick = { onResolutionChange(res) },
                            label = { Text(res.label) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Viewport Scaling", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScreenScalingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.screenScaling == mode,
                            onClick = { onScalingChange(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }

        // Keyboard, Mouse & Touch
        item {
            FluentCard {
                SectionHeader(
                    title = "Keyboard, Mouse & Touch",
                    subtitle = "Touchscreen-first tablet controls and HID options",
                    icon = Icons.Outlined.Keyboard
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Pointer Input Mode", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TouchInputMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.touchInputMode == mode,
                            onClick = { onTouchInputModeChange(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = String.format(Locale.US, "Trackpad Sensitivity: %.1fx", settings.pointerSensitivity),
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.pointerSensitivity,
                    onValueChange = onPointerSensitivityChange,
                    valueRange = 0.5f..2.0f
                )
                SettingSwitchRow(
                    title = "Show Function Key Row (F1–F12)",
                    subtitle = "Needed for UEFI setup and Windows recovery options",
                    checked = settings.showFunctionKeys,
                    onCheckedChange = onShowFunctionKeysChange,
                    testTag = "settings_fn_keys_switch"
                )
                SettingSwitchRow(
                    title = "Sticky Modifier Keys",
                    subtitle = "Automatically release Ctrl/Alt/Shift/Win after next key press",
                    checked = settings.stickyModifiers,
                    onCheckedChange = onStickyModifiersChange,
                    testTag = "settings_sticky_mods_switch"
                )
                SettingSwitchRow(
                    title = "Keyboard Haptic Feedback",
                    subtitle = "Vibrate subtly when tapping virtual HID keys",
                    checked = settings.keyboardHaptics,
                    onCheckedChange = onKeyboardHapticsChange,
                    testTag = "settings_haptics_switch"
                )
                SettingSwitchRow(
                    title = "Tap-to-Click on Guest Display",
                    subtitle = "Single tap sends left-click; long-press sends right-click",
                    checked = settings.tapToClick,
                    onCheckedChange = onTapToClickChange,
                    testTag = "settings_tap_click_switch"
                )
            }
        }

        // Notifications & ISO Auto-Scan
        item {
            FluentCard {
                SectionHeader(
                    title = "Notifications & ISO Auto-Scan",
                    subtitle = "Scoped-storage folder scanning and Android system alerts",
                    icon = Icons.Outlined.NotificationsActive
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingSwitchRow(
                    title = "Notification Alerts",
                    subtitle = "Post Android alerts for discovered ISOs, VM failures, and low RAM/storage",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = onNotificationsEnabledChange,
                    testTag = "settings_notifications_switch"
                )
                SettingSwitchRow(
                    title = "Auto-Scan ISO Folder on Launch",
                    subtitle = "Automatically inspect granted folder for .iso files when Windroid 11 opens",
                    checked = settings.autoScanIsoOnStartup,
                    onCheckedChange = onAutoScanIsoChange,
                    testTag = "settings_autoscan_switch"
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Notification Permission: ${if (state.notificationPermissionGranted) "Granted" else "Not Granted"}  •  Folder: ${if (state.hasFolderAccess) settings.isoFolderLabel.ifBlank { "Granted" } else "None"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!state.notificationPermissionGranted) {
                        Button(
                            onClick = onRequestNotificationPermission,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_grant_notifications_button")
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Grant Notification Permission")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onSendTestNotification,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_test_notification_button")
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Send Test Alert")
                        }
                    }
                    FilledTonalButton(
                        onClick = onGrantIsoFolder,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_grant_iso_folder_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.hasFolderAccess) "Change ISO Folder" else "Grant ISO Folder")
                    }
                    if (state.hasFolderAccess) {
                        OutlinedButton(
                            onClick = onRescanIsoFolder,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_rescan_iso_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan")
                        }
                        OutlinedButton(
                            onClick = onClearIsoFolder,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_clear_iso_folder_button")
                        ) {
                            Text("Clear Folder")
                        }
                    }
                }
            }
        }

        // Theme & Reset
        item {
            FluentCard {
                SectionHeader(
                    title = "Appearance & Maintenance",
                    subtitle = "Fluent Midnight dark mode is active by default",
                    icon = Icons.Outlined.DarkMode
                )
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_theme_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { showResetDialog = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_reset_button")
                ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Reset Settings to Defaults")
                }
            }
        }

        // Developer & Instagram
        item {
            val uriHandler = LocalUriHandler.current
            val instagramUrl = stringResource(id = R.string.developer_instagram_url)
            FluentCard {
                SectionHeader(
                    title = stringResource(id = R.string.developer_section_title),
                    subtitle = stringResource(id = R.string.developer_section_subtitle),
                    icon = Icons.Outlined.Person
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Developer Name: ${stringResource(id = R.string.developer_name_value)}",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = {
                        runCatching { uriHandler.openUri(instagramUrl) }
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_developer_instagram_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open Instagram profile"
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(id = R.string.developer_instagram_button))
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
