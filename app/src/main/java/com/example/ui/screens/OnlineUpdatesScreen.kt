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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.remote.AppUpdate
import com.example.data.remote.CloudUiState
import com.example.data.remote.DownloadAuditEntry
import com.example.data.remote.PublishUpdateRequest
import com.example.data.remote.UserSyncState
import com.example.domain.model.CheckStatus
import com.example.engine.FirmwareDownloadManager
import com.example.ui.OnlineDownloadUiState
import com.example.ui.components.AlertBanner
import com.example.ui.components.FluentCard
import com.example.ui.components.InfoTipBanner
import com.example.ui.components.LiquidGlassIndeterminateBar
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBytesHuman
import com.example.ui.theme.LocalWindroidColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineUpdatesScreen(
    userEmail: String?,
    displayName: String?,
    isAdminUser: Boolean,
    qemuNativeBundled: Boolean,
    firmwareCachedOffline: Boolean,
    updatesState: CloudUiState<List<AppUpdate>>,
    userSyncState: CloudUiState<UserSyncState?>,
    downloadLogsState: CloudUiState<List<DownloadAuditEntry>>,
    actionState: OnlineDownloadUiState,
    onDownloadFirmware: (AppUpdate?) -> Unit,
    onDownloadQemuPackage: (AppUpdate?) -> Unit,
    onSyncProfile: () -> Unit,
    onPublishUpdate: (PublishUpdateRequest) -> Unit,
    onArchiveUpdate: (String) -> Unit,
    onDeleteLog: (String) -> Unit,
    onSignOut: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalWindroidColors.current
    val uriHandler = LocalUriHandler.current
    var showAdminComposer by remember { mutableStateOf(false) }

    val latestUpdate = (updatesState as? CloudUiState.Success)?.data?.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("online_updates_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Live animated download progress card
        if (actionState.isDownloading) {
            item {
                FluentCard(elevated = true, borderColor = MaterialTheme.colorScheme.primary) {
                    SectionHeader(
                        title = actionState.title.ifBlank { "Downloading Runtime Assets" },
                        subtitle = "Streaming directly into offline app storage",
                        icon = Icons.Outlined.CloudDownload
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val detailText = buildString {
                        if (actionState.downloadedBytes > 0L) {
                            append(formatBytesHuman(actionState.downloadedBytes))
                            if (actionState.totalBytes > 0L) {
                                append(" / ")
                                append(formatBytesHuman(actionState.totalBytes))
                            }
                            if (actionState.speedBytesPerSec > 0L) {
                                append("  •  ")
                                append(formatBytesHuman(actionState.speedBytesPerSec))
                                append("/s")
                            }
                        } else {
                            append("Negotiating TLS stream...")
                        }
                    }
                    val fraction = actionState.fraction
                    if (fraction != null) {
                        LiquidGlassProgressBar(
                            label = actionState.stageLabel,
                            progress = fraction,
                            detailText = detailText,
                            modifier = Modifier.testTag("online_download_progress_bar")
                        )
                    } else {
                        LiquidGlassIndeterminateBar(
                            label = actionState.stageLabel,
                            detailText = detailText,
                            modifier = Modifier.testTag("online_download_indeterminate_bar")
                        )
                    }
                }
            }
        }

        // Action result banners
        actionState.lastCompletedMessage?.let { msg ->
            item {
                AlertBanner(
                    title = "Download Complete & Cached Offline",
                    message = msg,
                    severity = CheckStatus.PASS
                )
            }
        }
        actionState.lastErrorMessage?.let { msg ->
            item {
                AlertBanner(
                    title = "Cloud / Download Notice",
                    message = msg,
                    severity = CheckStatus.WARN
                )
            }
        }

        // Real QEMU & Firmware Offline Downloader Card
        item {
            FluentCard(elevated = true) {
                SectionHeader(
                    title = "QEMU & UEFI Online Downloader",
                    subtitle = "Download firmware & runtime packages online for full offline booting",
                    icon = Icons.Outlined.DownloadForOffline
                )
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = if (firmwareCachedOffline) "OVMF UEFI: Offline Ready" else "OVMF UEFI: Not Cached",
                        accent = if (firmwareCachedOffline) semantic.success else semantic.warning
                    )
                    StatusPill(
                        label = if (qemuNativeBundled) "QEMU ARM64: Linked" else "QEMU ARM64: Package/APK Needed",
                        accent = if (qemuNativeBundled) semantic.success else semantic.warning
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (qemuNativeBundled) {
                        "libqemu-system-x86_64.so is bundled in this APK's native library folder and EDK2 OVMF firmware downloads locally for 100% offline VM operation."
                    } else {
                        "Download EDK2 OVMF UEFI firmware right here for offline use. Because Android 16 (SDK 36) SELinux prevents executing native binaries downloaded into writable filesDir, use 'Download QEMU Package' to fetch the package from your online release URL or install the GitHub Actions QEMU-bundled APK."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onDownloadFirmware(latestUpdate) },
                        enabled = !actionState.isDownloading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("online_download_firmware_button")
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (firmwareCachedOffline) "Re-Download UEFI Pack" else "Download UEFI Firmware")
                    }

                    FilledTonalButton(
                        onClick = { onDownloadQemuPackage(latestUpdate) },
                        enabled = !actionState.isDownloading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("online_download_qemu_button")
                    ) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download QEMU Package")
                    }

                    val releaseUrl = latestUpdate?.qemuReleaseUrl?.trim().orEmpty()
                    if (releaseUrl.startsWith("https://")) {
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(releaseUrl) } },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("online_open_qemu_release_url")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Release Link")
                        }
                    }
                }
            }
        }

        // Account & Device Cloud Sync Status / Guest Mode
        item {
            FluentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader(
                        title = if (userEmail != null) "Online Database Account" else "Offline / Guest Mode",
                        subtitle = userEmail ?: "Running locally without Google account",
                        icon = if (userEmail != null) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync,
                        modifier = Modifier.weight(1f)
                    )
                    if (isAdminUser) {
                        StatusPill(label = "Admin", accent = MaterialTheme.colorScheme.primary)
                    } else if (userEmail == null) {
                        StatusPill(label = "Local", accent = MaterialTheme.colorScheme.secondary)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                if (userEmail == null) {
                    Text(
                        text = "You are using Windroid 11 in offline guest mode. Local VM execution, settings, and ISO firmware downloads work fully offline. Sign in with Google anytime to access the online updates database.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSignOut,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("guest_sign_in_button")
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign In with Google")
                        }
                    }
                } else {
                    when (userSyncState) {
                        is CloudUiState.Loading -> {
                            LiquidGlassIndeterminateBar(label = "Syncing device status with Firestore...")
                        }
                        is CloudUiState.Error -> {
                            AlertBanner(
                                title = "Sync Error",
                                message = userSyncState.message,
                                severity = CheckStatus.WARN
                            )
                        }
                        is CloudUiState.Success -> {
                            val profile = userSyncState.data
                            Text(
                                text = if (profile != null) {
                                    "Device: ${profile.deviceModel} • Installed Version: ${profile.installedUpdateVersion.ifBlank { BuildConfig.VERSION_NAME }}"
                                } else {
                                    "Cloud sync ready on Windroid 11 v${BuildConfig.VERSION_NAME}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onSyncProfile,
                            enabled = !actionState.isSyncingProfile,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("online_sync_profile_button")
                        ) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (actionState.isSyncingProfile) "Syncing..." else "Sync Device State")
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("updates_sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }
        }

        // Admin Publisher Card (only shown to verified admin email)
        if (isAdminUser) {
            item {
                AdminOnlineUpdatePublisherCard(
                    expanded = showAdminComposer,
                    isPublishing = actionState.isPublishingUpdate,
                    publishFeedback = actionState.publishFeedback,
                    onToggleExpanded = { showAdminComposer = !showAdminComposer },
                    onPublish = onPublishUpdate,
                    onClearFeedback = onDismissBanner
                )
            }
        }

        // Live Online Updates Feed from Firestore `/app_updates`
        item {
            SectionHeader(
                title = "Published Online Updates",
                subtitle = "Live manifests from your Firestore release database",
                icon = Icons.Outlined.SystemUpdate
            )
        }

        when (updatesState) {
            is CloudUiState.Loading -> {
                item {
                    FluentCard {
                        LiquidGlassIndeterminateBar(label = "Fetching online updates from Firestore...")
                    }
                }
            }
            is CloudUiState.Error -> {
                item {
                    AlertBanner(
                        title = "Unable to load online updates",
                        message = updatesState.message,
                        severity = CheckStatus.WARN
                    )
                }
            }
            is CloudUiState.Success -> {
                val updates = updatesState.data
                if (updates.isEmpty()) {
                    item {
                        FluentCard {
                            InfoTipBanner(
                                text = if (isAdminUser) {
                                    "No online updates published yet. Open 'Admin: Publish Online Update' above to push your first Windroid 11 + QEMU release live to all users!"
                                } else {
                                    "No custom releases published yet. You can still download the latest EDK2 OVMF UEFI firmware above for offline VM booting."
                                }
                            )
                        }
                    }
                } else {
                    items(updates, key = { it.id }) { update ->
                        FluentCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = update.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "v${update.versionName} (Build ${update.versionCode}) • ${update.channel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                StatusPill(
                                    label = if (update.mandatory) "Critical" else update.channel,
                                    accent = if (update.mandatory) semantic.warning else MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = update.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (update.qemuReleaseVersion.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "QEMU Target: ${update.qemuReleaseVersion}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onDownloadFirmware(update) },
                                    enabled = !actionState.isDownloading,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Apply UEFI Update")
                                }
                                if (update.qemuReleaseUrl.startsWith("https://")) {
                                    OutlinedButton(
                                        onClick = { onDownloadQemuPackage(update) },
                                        enabled = !actionState.isDownloading,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Download QEMU Asset")
                                    }
                                }
                                if (isAdminUser) {
                                    TextButton(
                                        onClick = { onArchiveUpdate(update.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Archive")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Per-User Download Audit History
        item {
            SectionHeader(
                title = "Your Cloud Download History",
                subtitle = "Synced per-user log of cached firmware and QEMU packages",
                icon = Icons.Outlined.History
            )
        }

        when (downloadLogsState) {
            is CloudUiState.Loading -> {
                item {
                    FluentCard {
                        LiquidGlassIndeterminateBar(label = "Loading download history...")
                    }
                }
            }
            is CloudUiState.Error -> {
                item {
                    AlertBanner(
                        title = "History Unavailable",
                        message = downloadLogsState.message,
                        severity = CheckStatus.WARN
                    )
                }
            }
            is CloudUiState.Success -> {
                val logs = downloadLogsState.data
                if (logs.isEmpty()) {
                    item {
                        FluentCard {
                            Text(
                                text = "No cloud-synced downloads recorded yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(logs.take(10), key = { it.id }) { entry ->
                        FluentCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "${entry.packageTitle} (${entry.versionName})",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${entry.artifactType} • ${entry.status} • ${formatBytesHuman(entry.bytesTransferred)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (entry.status) {
                                            "cached" -> semantic.success
                                            "failed" -> semantic.error
                                            else -> MaterialTheme.colorScheme.primary
                                        }
                                    )
                                    if (entry.detail.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = entry.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteLog(entry.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete download log"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminOnlineUpdatePublisherCard(
    expanded: Boolean,
    isPublishing: Boolean,
    publishFeedback: String?,
    onToggleExpanded: () -> Unit,
    onPublish: (PublishUpdateRequest) -> Unit,
    onClearFeedback: () -> Unit
) {
    var versionName by remember { mutableStateOf("1.2.0") }
    var versionCodeText by remember { mutableStateOf("2") }
    var channel by remember { mutableStateOf("stable") }
    var title by remember { mutableStateOf("QEMU 9.2 ARM64 + EDK2 OVMF Update") }
    var changelog by remember { mutableStateOf("Includes refreshed EDK2 OVMF UEFI blobs, NBD zero-copy ISO streaming, and improved Windows 11 boot stability.") }
    var ovmfCodeUrl by remember { mutableStateOf(FirmwareDownloadManager.OVMF_CODE_URL) }
    var ovmfVarsUrl by remember { mutableStateOf(FirmwareDownloadManager.OVMF_VARS_URL) }
    var qemuReleaseUrl by remember { mutableStateOf(FirmwareDownloadManager.DEFAULT_QEMU_RELEASE_URL) }
    var qemuReleaseVersion by remember { mutableStateOf("QEMU 9.2 ARM64") }
    var mandatory by remember { mutableStateOf(false) }

    FluentCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                title = "Admin: Publish Online Update",
                subtitle = "Push live release & QEMU links to Firestore",
                icon = Icons.Outlined.AdminPanelSettings,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onToggleExpanded) {
                Text(if (expanded) "Collapse" else "Create Update")
            }
        }

        publishFeedback?.let { feedback ->
            Spacer(modifier = Modifier.height(8.dp))
            AlertBanner(
                title = "Publisher Status",
                message = feedback,
                severity = if (feedback.startsWith("Published")) CheckStatus.PASS else CheckStatus.WARN
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = versionName,
                        onValueChange = { versionName = it },
                        label = { Text("Version") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = versionCodeText,
                        onValueChange = { versionCodeText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Build #") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("stable", "beta", "qemu-runtime").forEach { option ->
                        FilterChip(
                            selected = channel == option,
                            onClick = { channel = option },
                            label = { Text(option) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Release Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = changelog,
                    onValueChange = { changelog = it },
                    label = { Text("Changelog / Notes") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qemuReleaseVersion,
                    onValueChange = { qemuReleaseVersion = it },
                    label = { Text("QEMU Version Tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = qemuReleaseUrl,
                    onValueChange = { qemuReleaseUrl = it },
                    label = { Text("QEMU Package / APK HTTPS URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ovmfCodeUrl,
                    onValueChange = { ovmfCodeUrl = it },
                    label = { Text("OVMF_CODE.fd HTTPS URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ovmfVarsUrl,
                    onValueChange = { ovmfVarsUrl = it },
                    label = { Text("OVMF_VARS.fd HTTPS URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark as critical update", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = mandatory, onCheckedChange = { mandatory = it })
                }

                if (isPublishing) {
                    LiquidGlassIndeterminateBar(label = "Publishing update to Firestore...")
                } else {
                    Button(
                        onClick = {
                            onClearFeedback()
                            val code = versionCodeText.toLongOrNull()?.coerceIn(1L, 999_999L) ?: 1L
                            onPublish(
                                PublishUpdateRequest(
                                    versionName = versionName,
                                    versionCode = code,
                                    channel = channel,
                                    title = title,
                                    changelog = changelog,
                                    ovmfCodeUrl = ovmfCodeUrl,
                                    ovmfVarsUrl = ovmfVarsUrl,
                                    qemuReleaseUrl = qemuReleaseUrl,
                                    qemuReleaseVersion = qemuReleaseVersion,
                                    mandatory = mandatory
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("admin_publish_update_button")
                    ) {
                        Icon(Icons.Outlined.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Publish Online Update")
                    }
                }
            }
        }
    }
}
