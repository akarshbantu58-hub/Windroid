package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class AppUpdate(
    @DocumentId val id: String = "",
    val active: Boolean = true,
    val versionName: String = "",
    val versionCode: Long = 1L,
    val channel: String = "stable",
    val title: String = "",
    val changelog: String = "",
    val ovmfCodeUrl: String = "",
    val ovmfVarsUrl: String = "",
    val qemuReleaseUrl: String = "",
    val qemuReleaseVersion: String = "",
    val mandatory: Boolean = false,
    val publishedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSyncState(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val deviceModel: String = "",
    val installedUpdateVersion: String = "",
    val firmwareCached: Boolean = false,
    val qemuLinked: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DownloadAuditEntry(
    @DocumentId val id: String = "",
    val packageTitle: String = "",
    val versionName: String = "",
    val artifactType: String = "firmware",
    val status: String = "downloading",
    val bytesTransferred: Long = 0L,
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class PublishUpdateRequest(
    val versionName: String,
    val versionCode: Long,
    val channel: String,
    val title: String,
    val changelog: String,
    val ovmfCodeUrl: String,
    val ovmfVarsUrl: String,
    val qemuReleaseUrl: String,
    val qemuReleaseVersion: String,
    val mandatory: Boolean
)
