package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.BuildConfig
import com.example.domain.model.CheckStatus
import com.example.domain.model.LogLevel
import com.example.ui.WindroidUiState
import com.example.ui.components.AlertBanner
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.FluentCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalWindroidColors
import java.util.Locale

private data class TroubleshootingItem(
    val title: String,
    val detail: String
)

private val troubleshootingItems = listOf(
    TroubleshootingItem(
        title = "UEFI Boot Manager missing Windows DVD entry",
        detail = "Verify the ISO was opened with persistable SAF permission and passed ISO-9660 + El Torito sector checks, attached on AHCI as ide-cd with bootindex=0, and that OVMF_VARS.fd has not locked BootOrder to the empty hard disk."
    ),
    TroubleshootingItem(
        title = "Galaxy Tab A9 (SM-X110) 4 GB RAM & Storage Limits",
        detail = "Full Windows 11 x64 officially requires 4 GB RAM and 64 GB storage plus TPM 2.0/Secure Boot. With ~1.1 GB free host RAM, assigning >= 2 GB guest RAM risks Android LMKD kills. Free at least 20+ GB internal storage before testing an installer + qcow2 disk."
    ),
    TroubleshootingItem(
        title = "Connecting the Native QEMU / QubeVM Engine",
        detail = "Implement com.example.engine.VmEngineBridge in the Android JNI layer (linking qemu-system-x86_64, OVMF_CODE.fd, OVMF_VARS.fd, and VNC/Surface framebuffer streaming). See docs/NATIVE_INTEGRATION.md."
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    state: WindroidUiState,
    onSelectLogFilter: (LogLevel?) -> Unit,
    onCopyReport: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val host = state.hostInfo
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        ConfirmActionDialog(
            title = "Clear diagnostic logs?",
            message = "This removes current timestamped log entries from memory. Settings and VM configuration are unaffected.",
            confirmLabel = "Clear Logs",
            onConfirm = {
                showClearDialog = false
                onClearLogs()
            },
            onDismiss = { showClearDialog = false }
        )
    }

    val filteredLogs = remember(state.logs, state.logFilter) {
        val list = if (state.logFilter == null) state.logs else state.logs.filter { it.level == state.logFilter }
        list.reversed()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            FluentCard {
                SectionHeader(
                    title = "Application & Device Telemetry",
                    subtitle = "Sanitized hardware and runtime facts for troubleshooting",
                    icon = Icons.Outlined.Devices
                )
                Spacer(modifier = Modifier.height(12.dp))
                DiagnosticKeyValue("App Version", "${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
                DiagnosticKeyValue("Application ID", BuildConfig.APPLICATION_ID)
                DiagnosticKeyValue("Device", "${host.manufacturer} ${host.model} (${host.device})")
                DiagnosticKeyValue("Android OS", "Android ${host.androidRelease} (SDK ${host.sdkInt})")
                DiagnosticKeyValue("ABIs", host.abis.joinToString().ifBlank { "Unknown" })
                DiagnosticKeyValue("Host CPU / RAM", "${host.hostCpuCores} cores • ${host.availRamMb} / ${host.totalRamMb} MB free")
                DiagnosticKeyValue(
                    "Internal Storage",
                    String.format(Locale.US, "%.2f / %.2f GB free", host.availStorageGb, host.totalStorageGb)
                )
                DiagnosticKeyValue("Engine Bridge", state.engineProbe.summary)

                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCopyReport,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("diagnostics_copy_report_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Diagnostic Report")
                    }
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("diagnostics_clear_logs_button")
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Logs")
                    }
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "VM Startup & Engine Errors",
                    subtitle = "Reported Java/Kotlin exceptions and engine bridge failures",
                    icon = Icons.Outlined.BugReport
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.lastErrorTitle != null && state.lastErrorDetail != null) {
                    AlertBanner(
                        title = state.lastErrorTitle,
                        message = "${state.lastErrorDetail}\nRemediation: ${state.lastErrorRemediation.orEmpty()}".trim(),
                        severity = CheckStatus.FAIL
                    )
                } else {
                    AlertBanner(
                        title = "No Startup Faults Triggered Yet",
                        message = if (state.engineProbe.isNativeEngineLinked) {
                            "Engine bridge is healthy."
                        } else {
                            "Native QEMU engine is currently disconnected; attempting Start VM will record ERR_NATIVE_ENGINE_MISSING cleanly."
                        },
                        severity = if (state.engineProbe.isNativeEngineLinked) CheckStatus.PASS else CheckStatus.WARN
                    )
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Timestamped Diagnostic Logs",
                    subtitle = "${filteredLogs.size} entries shown",
                    icon = Icons.Outlined.Terminal
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.logFilter == null,
                        onClick = { onSelectLogFilter(null) },
                        label = { Text("All (${state.logs.size})") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    LogLevel.entries.forEach { level ->
                        val count = state.logs.count { it.level == level }
                        FilterChip(
                            selected = state.logFilter == level,
                            onClick = { onSelectLogFilter(level) },
                            label = { Text("${level.badge} ($count)") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }

        items(filteredLogs, key = { it.id }) { entry ->
            val accent = when (entry.level) {
                LogLevel.INFO -> MaterialTheme.colorScheme.primary
                LogLevel.WARN -> semantic.warning
                LogLevel.ERROR -> semantic.error
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = semantic.cardSurface,
                border = BorderStroke(1.dp, semantic.cardBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${entry.timestamp} • ${entry.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = entry.level.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            FluentCard {
                SectionHeader(
                    title = "Troubleshooting & Native Integration Guide",
                    subtitle = "Tap a topic to expand diagnostics guidance",
                    icon = Icons.Outlined.HelpOutline
                )
                Spacer(modifier = Modifier.height(8.dp))
                troubleshootingItems.forEach { item ->
                    TroubleshootingRow(item = item)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticKeyValue(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun TroubleshootingRow(item: TroubleshootingItem) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = item.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}
