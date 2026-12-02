package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.domain.model.DiscoveredIsoItem
import com.example.domain.model.IsoInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.charset.StandardCharsets

data class FolderScanResult(
    val folderUriString: String = "",
    val folderLabel: String = "",
    val hasPermission: Boolean = false,
    val items: List<DiscoveredIsoItem> = emptyList(),
    val errorMessage: String? = null
)

class IsoDocumentManager(private val context: Context) {

    suspend fun inspectAndPersistUri(uri: Uri): IsoInspectionResult = withContext(Dispatchers.IO) {
        var persistableGranted = false
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            persistableGranted = true
        } catch (_: SecurityException) {
            persistableGranted = hasPersistedReadPermission(uri)
        } catch (_: IllegalArgumentException) {
            persistableGranted = false
        }

        inspectUriInternal(uri, persistableGranted)
    }

    suspend fun revalidateSavedUri(uriString: String): IsoInspectionResult = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) {
            return@withContext IsoInspectionResult()
        }
        val uri = Uri.parse(uriString)
        val persistable = hasPersistedReadPermission(uri)
        inspectUriInternal(uri, persistable)
    }

    suspend fun persistAndScanFolder(treeUri: Uri): FolderScanResult = withContext(Dispatchers.IO) {
        var granted = false
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            granted = true
        } catch (_: SecurityException) {
            granted = hasPersistedReadPermission(treeUri)
        } catch (_: IllegalArgumentException) {
            granted = false
        }
        scanTreeInternal(treeUri, granted)
    }

    suspend fun rescanSavedFolder(treeUriString: String): FolderScanResult = withContext(Dispatchers.IO) {
        if (treeUriString.isBlank()) {
            return@withContext FolderScanResult()
        }
        val treeUri = Uri.parse(treeUriString)
        val granted = hasPersistedReadPermission(treeUri)
        if (!granted) {
            return@withContext FolderScanResult(
                folderUriString = treeUriString,
                folderLabel = extractFolderLabel(treeUri),
                hasPermission = false,
                errorMessage = "Saved folder permission was revoked by Android. Grant folder access again."
            )
        }
        scanTreeInternal(treeUri, true)
    }

    private fun scanTreeInternal(treeUri: Uri, hasPermission: Boolean): FolderScanResult {
        val label = extractFolderLabel(treeUri)
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val discovered = mutableListOf<DiscoveredIsoItem>()
            scanDirectoryRecursive(
                treeUri = treeUri,
                parentDocId = rootDocId,
                folderPath = label,
                depth = 0,
                maxDepth = 2,
                results = discovered
            )
            FolderScanResult(
                folderUriString = treeUri.toString(),
                folderLabel = label,
                hasPermission = hasPermission,
                items = discovered.sortedBy { it.displayName.lowercase() }
            )
        } catch (e: Exception) {
            FolderScanResult(
                folderUriString = treeUri.toString(),
                folderLabel = label,
                hasPermission = hasPermission,
                errorMessage = "Folder scan failed: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun scanDirectoryRecursive(
        treeUri: Uri,
        parentDocId: String,
        folderPath: String,
        depth: Int,
        maxDepth: Int,
        results: MutableList<DiscoveredIsoItem>
    ) {
        if (depth > maxDepth || results.size >= 100) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (cursor.moveToNext() && results.size < 100) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    scanDirectoryRecursive(
                        treeUri = treeUri,
                        parentDocId = docId,
                        folderPath = "$folderPath/$name",
                        depth = depth + 1,
                        maxDepth = maxDepth,
                        results = results
                    )
                } else if (
                    name.endsWith(".iso", ignoreCase = true) ||
                    mime.equals("application/x-iso9660-image", ignoreCase = true)
                ) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results += DiscoveredIsoItem(
                        uriString = docUri.toString(),
                        displayName = name,
                        sizeBytes = size,
                        folderLabel = folderPath
                    )
                }
            }
        }
    }

    private fun extractFolderLabel(treeUri: Uri): String {
        val raw = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: treeUri.lastPathSegment
            ?: "Selected Folder"
        return raw.substringAfter(':', raw).ifBlank { "Device Storage" }
    }

    fun hasSavedFolderPermission(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return runCatching { hasPersistedReadPermission(Uri.parse(uriString)) }.getOrDefault(false)
    }

    private fun hasPersistedReadPermission(uri: Uri): Boolean {
        return context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
    }

    private fun inspectUriInternal(uri: Uri, persistableGranted: Boolean): IsoInspectionResult {
        var displayName = uri.lastPathSegment ?: "selected.iso"
        var sizeBytes = 0L

        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (e: Exception) {
            return IsoInspectionResult(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                isReadable = false,
                hasPersistablePermission = persistableGranted,
                statusMessage = "Unable to query document metadata: ${e.message ?: e.javaClass.simpleName}"
            )
        }

        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = readUpTo(stream, 18 * 2048)
                val pvdOffset = 16 * 2048
                val bootOffset = 17 * 2048

                var hasIsoMagic = false
                var volumeId = ""
                if (header.size >= pvdOffset + 72) {
                    val sig = String(header, pvdOffset + 1, 5, StandardCharsets.US_ASCII)
                    hasIsoMagic = header[pvdOffset].toInt() == 1 && sig == "CD001"
                    if (hasIsoMagic) {
                        volumeId = String(header, pvdOffset + 40, 32, StandardCharsets.US_ASCII).trim()
                    }
                }

                var hasElTorito = false
                if (header.size >= bootOffset + 30) {
                    val bootMagic = String(header, bootOffset + 7, 23, StandardCharsets.US_ASCII)
                    hasElTorito = header[bootOffset].toInt() == 0 &&
                        bootMagic == "EL TORITO SPECIFICATION"
                }

                val status = when {
                    sizeBytes <= 0L && header.isEmpty() ->
                        "Selected file appears empty or unreadable."
                    !hasIsoMagic ->
                        "Readable file ($displayName), but ISO-9660 CD001 header was not found."
                    !hasElTorito ->
                        "ISO-9660 readable ($volumeId), but El Torito boot catalog not found at sector 17."
                    else ->
                        "Verified readable ISO-9660 + El Torito image (${volumeId.ifBlank { displayName }}). Bootability still depends on native QEMU + OVMF execution."
                }

                IsoInspectionResult(
                    uriString = uri.toString(),
                    displayName = displayName,
                    sizeBytes = sizeBytes,
                    isReadable = true,
                    hasPersistablePermission = persistableGranted,
                    hasIso9660Magic = hasIsoMagic,
                    volumeId = volumeId,
                    hasElToritoBootCatalog = hasElTorito,
                    statusMessage = status
                )
            } ?: IsoInspectionResult(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                isReadable = false,
                hasPersistablePermission = persistableGranted,
                statusMessage = "Document input stream returned null."
            )
        } catch (e: Exception) {
            IsoInspectionResult(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                isReadable = false,
                hasPersistablePermission = persistableGranted,
                statusMessage = "ISO read check failed: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        var totalRead = 0
        while (totalRead < maxBytes) {
            val read = stream.read(buffer, totalRead, maxBytes - totalRead)
            if (read <= 0) break
            totalRead += read
        }
        return if (totalRead == maxBytes) buffer else buffer.copyOf(totalRead)
    }
}
