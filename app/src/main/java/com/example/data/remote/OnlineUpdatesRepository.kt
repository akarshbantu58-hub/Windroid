package com.example.data.remote

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class OnlineUpdatesRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud updates.")
    }

    fun observeUpdates(): Flow<List<AppUpdate>> = flow {
        val uid = requireUserId()
        val path = COLLECTION_APP_UPDATES
        emitAll(
            db.collection(COLLECTION_APP_UPDATES)
                .whereEqualTo("active", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AppUpdate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.versionCode }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserSyncState(userId: String): Flow<UserSyncState?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user sync listener." }
        val path = "$COLLECTION_USERS/$userId"
        emitAll(
            db.collection(COLLECTION_USERS)
                .document(userId)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserSyncState::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeDownloadLogs(userId: String): Flow<List<DownloadAuditEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user download log listener." }
        val path = "$COLLECTION_USERS/$userId/$SUBCOLLECTION_DOWNLOAD_LOGS"
        emitAll(
            db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(SUBCOLLECTION_DOWNLOAD_LOGS)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DownloadAuditEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertUserSyncState(
        userId: String,
        displayName: String,
        deviceModel: String,
        installedUpdateVersion: String,
        firmwareCached: Boolean,
        qemuLinked: Boolean
    ): Result<Unit> {
        val docPath = "$COLLECTION_USERS/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user sync write." }
            val cleanName = displayName.trim().ifBlank { "Windroid User" }.take(80)
            val cleanModel = deviceModel.trim().ifBlank { "Android ARM64" }.take(120)
            val cleanVersion = installedUpdateVersion.trim().take(30)

            val docRef = db.collection(COLLECTION_USERS).document(userId)
            val existingSnap = docRef.get().await()
            if (!existingSnap.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "deviceModel" to cleanModel,
                    "installedUpdateVersion" to cleanVersion,
                    "firmwareCached" to firmwareCached,
                    "qemuLinked" to qemuLinked,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "displayName" to cleanName,
                    "deviceModel" to cleanModel,
                    "installedUpdateVersion" to cleanVersion,
                    "firmwareCached" to firmwareCached,
                    "qemuLinked" to qemuLinked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun publishOnlineUpdate(request: PublishUpdateRequest): Result<String> {
        var docPath = COLLECTION_APP_UPDATES
        return try {
            val uid = requireUserId()
            val versionName = request.versionName.trim()
            val title = request.title.trim()
            val changelog = request.changelog.trim()
            val channel = request.channel.trim()
            val ovmfCodeUrl = request.ovmfCodeUrl.trim()
            val ovmfVarsUrl = request.ovmfVarsUrl.trim()
            val qemuReleaseUrl = request.qemuReleaseUrl.trim()
            val qemuReleaseVersion = request.qemuReleaseVersion.trim()

            require(versionName.length in 1..30) { "Version name must be 1–30 characters." }
            require(request.versionCode in 1L..999_999L) { "Version code must be between 1 and 999999." }
            require(channel in ALLOWED_CHANNELS) { "Channel must be stable, beta, or qemu-runtime." }
            require(title.length in 3..100) { "Title must be 3–100 characters." }
            require(changelog.length in 3..2000) { "Changelog must be 3–2000 characters." }
            require(ovmfCodeUrl.length <= 500 && ovmfVarsUrl.length <= 500 && qemuReleaseUrl.length <= 500) {
                "URLs must be 500 characters or less."
            }
            require(qemuReleaseVersion.length <= 60) { "QEMU version label must be 60 characters or less." }

            val docId = "rel_${request.versionCode}_${System.currentTimeMillis()}"
            val docRef = db.collection(COLLECTION_APP_UPDATES).document(docId)
            docPath = docRef.path

            val payload = mapOf(
                "active" to true,
                "versionName" to versionName,
                "versionCode" to request.versionCode,
                "channel" to channel,
                "title" to title,
                "changelog" to changelog,
                "ovmfCodeUrl" to ovmfCodeUrl,
                "ovmfVarsUrl" to ovmfVarsUrl,
                "qemuReleaseUrl" to qemuReleaseUrl,
                "qemuReleaseVersion" to qemuReleaseVersion,
                "mandatory" to request.mandatory,
                "publishedByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun archiveOnlineUpdate(updateId: String): Result<Unit> {
        val docPath = "$COLLECTION_APP_UPDATES/$updateId"
        return try {
            requireUserId()
            require(updateId.isNotBlank()) { "Update ID must not be blank." }
            db.collection(COLLECTION_APP_UPDATES).document(updateId)
                .update(
                    mapOf(
                        "active" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createDownloadLog(
        userId: String,
        packageTitle: String,
        versionName: String,
        artifactType: String,
        status: String,
        bytesTransferred: Long,
        detail: String
    ): Result<String> {
        var docPath = "$COLLECTION_USERS/$userId/$SUBCOLLECTION_DOWNLOAD_LOGS"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user download log create." }
            val cleanType = if (artifactType in ALLOWED_ARTIFACT_TYPES) artifactType else "firmware"
            val cleanStatus = if (status in ALLOWED_DOWNLOAD_STATUSES) status else "downloading"
            val docId = "dl_${System.currentTimeMillis()}"
            val docRef = db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(SUBCOLLECTION_DOWNLOAD_LOGS)
                .document(docId)
            docPath = docRef.path

            val payload = mapOf(
                "packageTitle" to packageTitle.trim().ifBlank { "Package" }.take(100),
                "versionName" to versionName.trim().ifBlank { "1.0.0" }.take(40),
                "artifactType" to cleanType,
                "status" to cleanStatus,
                "bytesTransferred" to bytesTransferred.coerceAtLeast(0L),
                "detail" to detail.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDownloadLog(
        userId: String,
        logId: String,
        status: String,
        bytesTransferred: Long,
        detail: String
    ): Result<Unit> {
        val docPath = "$COLLECTION_USERS/$userId/$SUBCOLLECTION_DOWNLOAD_LOGS/$logId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user download log update." }
            require(logId.isNotBlank()) { "Log ID must not be blank." }
            val cleanStatus = if (status in ALLOWED_DOWNLOAD_STATUSES) status else "failed"
            db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(SUBCOLLECTION_DOWNLOAD_LOGS)
                .document(logId)
                .update(
                    mapOf(
                        "status" to cleanStatus,
                        "bytesTransferred" to bytesTransferred.coerceAtLeast(0L),
                        "detail" to detail.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDownloadLog(userId: String, logId: String): Result<Unit> {
        val docPath = "$COLLECTION_USERS/$userId/$SUBCOLLECTION_DOWNLOAD_LOGS/$logId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user download log delete." }
            require(logId.isNotBlank()) { "Log ID must not be blank." }
            db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(SUBCOLLECTION_DOWNLOAD_LOGS)
                .document(logId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION_APP_UPDATES = "app_updates"
        const val COLLECTION_USERS = "users"
        const val SUBCOLLECTION_DOWNLOAD_LOGS = "download_logs"
        const val ADMIN_EMAIL = "akarshbantu58@gmail.com"
        val ALLOWED_CHANNELS = setOf("stable", "beta", "qemu-runtime")
        val ALLOWED_ARTIFACT_TYPES = setOf("firmware", "qemu-package", "app-update")
        val ALLOWED_DOWNLOAD_STATUSES = setOf("downloading", "cached", "failed", "opened-installer")
    }
}
