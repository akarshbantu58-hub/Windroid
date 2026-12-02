package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.HostSystemInspector
import com.example.data.remote.AppUpdate
import com.example.data.remote.CloudUiState
import com.example.data.remote.DownloadAuditEntry
import com.example.data.remote.OnlineUpdatesRepository
import com.example.data.remote.PublishUpdateRequest
import com.example.data.remote.UserSyncState
import com.example.engine.FirmwareDownloadManager
import com.example.engine.VmEngineBridge
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnlineDownloadUiState(
    val isDownloading: Boolean = false,
    val title: String = "",
    val stageLabel: String = "",
    val fraction: Float? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val lastCompletedMessage: String? = null,
    val lastErrorMessage: String? = null,
    val isPublishingUpdate: Boolean = false,
    val publishFeedback: String? = null,
    val isSyncingProfile: Boolean = false
)

class OnlineUpdatesViewModel(
    private val repository: OnlineUpdatesRepository,
    private val firmwareDownloader: FirmwareDownloadManager,
    private val hostInspector: HostSystemInspector,
    private val engineBridge: VmEngineBridge,
    val currentUserId: String,
    val currentUserEmail: String?,
    val isEmailVerified: Boolean,
    val displayName: String?
) : ViewModel() {

    val isAdminUser: Boolean =
        currentUserEmail.equals(OnlineUpdatesRepository.ADMIN_EMAIL, ignoreCase = true) && isEmailVerified

    private val _actionState = MutableStateFlow(OnlineDownloadUiState())
    val actionState: StateFlow<OnlineDownloadUiState> = _actionState.asStateFlow()

    val updatesState: StateFlow<CloudUiState<List<AppUpdate>>> = repository.observeUpdates()
        .map<List<AppUpdate>, CloudUiState<List<AppUpdate>>> { CloudUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing online updates", rootError)
            emit(CloudUiState.Error(rootError.message ?: "Failed to load online updates"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    val userSyncState: StateFlow<CloudUiState<UserSyncState?>> = repository.observeUserSyncState(currentUserId)
        .map<UserSyncState?, CloudUiState<UserSyncState?>> { CloudUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing user sync state", rootError)
            emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud sync status"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    val downloadLogsState: StateFlow<CloudUiState<List<DownloadAuditEntry>>> = repository.observeDownloadLogs(currentUserId)
        .map<List<DownloadAuditEntry>, CloudUiState<List<DownloadAuditEntry>>> { CloudUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing download logs", rootError)
            emit(CloudUiState.Error(rootError.message ?: "Failed to load download history"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    init {
        syncDeviceTelemetryToCloud()
    }

    fun syncDeviceTelemetryToCloud(installedVersion: String = BuildConfig.VERSION_NAME) {
        viewModelScope.launch {
            _actionState.update { it.copy(isSyncingProfile = true) }
            val host = hostInspector.inspectHost()
            val probe = engineBridge.probeEngineAvailability()
            val fwCached = firmwareDownloader.isFirmwareCachedOffline()
            val modelLabel = "${host.manufacturer} ${host.model}".trim().ifBlank { "Android ARM64" }

            val res = repository.upsertUserSyncState(
                userId = currentUserId,
                displayName = displayName?.takeIf { it.isNotBlank() } ?: (currentUserEmail ?: "Windroid User"),
                deviceModel = modelLabel,
                installedUpdateVersion = installedVersion,
                firmwareCached = fwCached,
                qemuLinked = probe.isNativeEngineLinked
            )
            _actionState.update {
                it.copy(
                    isSyncingProfile = false,
                    lastErrorMessage = res.exceptionOrNull()?.localizedMessage ?: it.lastErrorMessage
                )
            }
        }
    }

    fun downloadFirmwareFromOnline(update: AppUpdate?, forceRefresh: Boolean = true) {
        if (_actionState.value.isDownloading) return
        viewModelScope.launch {
            val version = update?.versionName?.ifBlank { "EDK2-Nightly" } ?: "EDK2-Nightly"
            val title = update?.title?.ifBlank { "EDK2 OVMF UEFI Firmware" } ?: "EDK2 OVMF UEFI Firmware"
            val codeUrl = update?.ovmfCodeUrl?.takeIf { it.startsWith("https://") }
                ?: FirmwareDownloadManager.OVMF_CODE_URL
            val varsUrl = update?.ovmfVarsUrl?.takeIf { it.startsWith("https://") }
                ?: FirmwareDownloadManager.OVMF_VARS_URL

            _actionState.update {
                it.copy(
                    isDownloading = true,
                    title = title,
                    stageLabel = "Connecting to UEFI firmware mirror...",
                    fraction = null,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    lastCompletedMessage = null,
                    lastErrorMessage = null
                )
            }

            val logId = repository.createDownloadLog(
                userId = currentUserId,
                packageTitle = title,
                versionName = version,
                artifactType = "firmware",
                status = "downloading",
                bytesTransferred = 0L,
                detail = "Downloading EDK2 OVMF firmware for offline use"
            ).getOrNull()

            val result = firmwareDownloader.ensureOfflineFirmwareWithProgress(
                codeUrl = codeUrl,
                varsUrl = varsUrl,
                forceRefresh = forceRefresh
            ) { progress ->
                _actionState.update {
                    it.copy(
                        stageLabel = progress.stage,
                        fraction = progress.fraction,
                        downloadedBytes = progress.downloadedBytes,
                        totalBytes = progress.totalBytes,
                        speedBytesPerSec = progress.bytesPerSec
                    )
                }
            }

            when (result) {
                is FirmwareDownloadManager.DownloadResult.Downloaded -> {
                    if (logId != null) {
                        repository.updateDownloadLog(
                            userId = currentUserId,
                            logId = logId,
                            status = "cached",
                            bytesTransferred = result.totalBytes,
                            detail = result.detail
                        )
                    }
                    syncDeviceTelemetryToCloud(installedVersion = version)
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = 1f,
                            lastCompletedMessage = result.detail
                        )
                    }
                }
                is FirmwareDownloadManager.DownloadResult.AlreadyCached -> {
                    if (logId != null) {
                        repository.updateDownloadLog(
                            userId = currentUserId,
                            logId = logId,
                            status = "cached",
                            bytesTransferred = result.totalBytes,
                            detail = result.detail
                        )
                    }
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = 1f,
                            lastCompletedMessage = result.detail
                        )
                    }
                }
                is FirmwareDownloadManager.DownloadResult.Failed -> {
                    if (logId != null) {
                        repository.updateDownloadLog(
                            userId = currentUserId,
                            logId = logId,
                            status = "failed",
                            bytesTransferred = _actionState.value.downloadedBytes,
                            detail = result.reason
                        )
                    }
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = null,
                            lastErrorMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun downloadQemuReleasePackage(update: AppUpdate?) {
        if (_actionState.value.isDownloading) return
        viewModelScope.launch {
            val url = update?.qemuReleaseUrl?.trim()
                ?.takeIf { it.startsWith("https://") }
                ?: FirmwareDownloadManager.DEFAULT_QEMU_RELEASE_URL
            val version = update?.qemuReleaseVersion?.ifBlank { "QEMU 9.x ARM64" } ?: "QEMU-OVMF Bundle"
            val title = update?.title?.ifBlank { "QEMU Runtime Package" } ?: "QEMU Runtime Package"

            _actionState.update {
                it.copy(
                    isDownloading = true,
                    title = "QEMU Package ($version)",
                    stageLabel = "Downloading package from online release database...",
                    fraction = null,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    speedBytesPerSec = 0L,
                    lastCompletedMessage = null,
                    lastErrorMessage = null
                )
            }

            val logId = repository.createDownloadLog(
                userId = currentUserId,
                packageTitle = title,
                versionName = version,
                artifactType = "qemu-package",
                status = "downloading",
                bytesTransferred = 0L,
                detail = "Downloading QEMU runtime package"
            ).getOrNull()

            val result = firmwareDownloader.downloadQemuPackageBundle(
                packageUrl = url,
                versionLabel = version
            ) { progress ->
                _actionState.update {
                    it.copy(
                        stageLabel = progress.stage,
                        fraction = progress.fraction,
                        downloadedBytes = progress.downloadedBytes,
                        totalBytes = progress.totalBytes,
                        speedBytesPerSec = progress.bytesPerSec
                    )
                }
            }

            when (result) {
                is FirmwareDownloadManager.DownloadResult.Downloaded -> {
                    if (logId != null) {
                        repository.updateDownloadLog(
                            userId = currentUserId,
                            logId = logId,
                            status = "cached",
                            bytesTransferred = result.totalBytes,
                            detail = result.detail
                        )
                    }
                    syncDeviceTelemetryToCloud(installedVersion = version)
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = 1f,
                            lastCompletedMessage = result.detail
                        )
                    }
                }
                is FirmwareDownloadManager.DownloadResult.AlreadyCached -> {
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = 1f,
                            lastCompletedMessage = result.detail
                        )
                    }
                }
                is FirmwareDownloadManager.DownloadResult.Failed -> {
                    if (logId != null) {
                        repository.updateDownloadLog(
                            userId = currentUserId,
                            logId = logId,
                            status = "failed",
                            bytesTransferred = _actionState.value.downloadedBytes,
                            detail = result.reason
                        )
                    }
                    _actionState.update {
                        it.copy(
                            isDownloading = false,
                            fraction = null,
                            lastErrorMessage = result.reason
                        )
                    }
                }
            }
        }
    }

    fun publishOnlineUpdate(request: PublishUpdateRequest) {
        viewModelScope.launch {
            _actionState.update { it.copy(isPublishingUpdate = true, publishFeedback = null) }
            val result = repository.publishOnlineUpdate(request)
            _actionState.update {
                it.copy(
                    isPublishingUpdate = false,
                    publishFeedback = result.fold(
                        onSuccess = { docId -> "Published online update ($docId) to all connected users." },
                        onFailure = { err -> "Publish failed: ${err.localizedMessage ?: "Unauthorized or invalid data"}" }
                    )
                )
            }
        }
    }

    fun archiveOnlineUpdate(updateId: String) {
        viewModelScope.launch {
            val result = repository.archiveOnlineUpdate(updateId)
            if (result.isFailure) {
                _actionState.update {
                    it.copy(lastErrorMessage = result.exceptionOrNull()?.localizedMessage ?: "Archive failed")
                }
            }
        }
    }

    fun deleteDownloadLog(logId: String) {
        viewModelScope.launch {
            repository.deleteDownloadLog(currentUserId, logId)
        }
    }

    fun dismissBanner() {
        _actionState.update {
            it.copy(lastCompletedMessage = null, lastErrorMessage = null, publishFeedback = null)
        }
    }

    private companion object {
        const val TAG = "OnlineUpdatesVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
