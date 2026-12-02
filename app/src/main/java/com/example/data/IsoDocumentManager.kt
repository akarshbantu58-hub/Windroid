package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.IsoInspectionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.charset.StandardCharsets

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
