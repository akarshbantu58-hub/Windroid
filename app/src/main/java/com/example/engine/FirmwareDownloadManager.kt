package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Downloads non-executable EDK2 OVMF UEFI firmware images (`OVMF_CODE.fd` & `OVMF_VARS.fd`)
 * and online QEMU release packages/archives into app-private storage with real byte-level progress
 * and offline verification.
 *
 * Note: On Android 10–16 (`targetSdk 36`), SELinux W^X blocks executing native binaries from
 * writable `filesDir` (`app_data_file` noexec), so `libqemu-system-x86_64.so` must be packaged in
 * `jniLibs/arm64-v8a/` (`nativeLibraryDir`) inside the installed APK.
 */
class FirmwareDownloadManager(
    private val context: Context,
    private val locator: QemuRuntimeLocator = QemuRuntimeLocator(context)
) {

    data class DownloadProgress(
        val stage: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val fraction: Float?,
        val bytesPerSec: Long
    )

    sealed class DownloadResult {
        data class AlreadyCached(val detail: String, val totalBytes: Long = 0L) : DownloadResult()
        data class Downloaded(
            val detail: String,
            val totalBytes: Long = 0L,
            val sha256: String = "",
            val localFile: File? = null
        ) : DownloadResult()
        data class Failed(val reason: String) : DownloadResult()
    }

    fun isFirmwareCachedOffline(): Boolean {
        val fwDir = File(context.filesDir, "firmware")
        val code = File(fwDir, "OVMF_CODE_4M.fd").takeIf { it.exists() }
            ?: File(fwDir, "OVMF_CODE.fd").takeIf { it.exists() }
        val vars = File(fwDir, "OVMF_VARS.fd").takeIf { it.exists() }
            ?: File(fwDir, "OVMF_VARS_4M.fd").takeIf { it.exists() }
        return code != null && vars != null && isValidUefiImage(code) && isValidUefiImage(vars)
    }

    fun getCachedQemuPackageFile(): File? {
        val dir = File(context.filesDir, "qemu_downloads")
        if (!dir.exists()) return null
        return dir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") && it.length() > 0L }
            ?.maxByOrNull { it.lastModified() }
    }

    suspend fun ensureOfflineFirmware(
        onProgress: (String) -> Unit = {}
    ): DownloadResult = ensureOfflineFirmwareWithProgress(
        codeUrl = OVMF_CODE_URL,
        varsUrl = OVMF_VARS_URL,
        forceRefresh = false
    ) { progress ->
        onProgress(progress.stage)
    }

    suspend fun ensureOfflineFirmwareWithProgress(
        codeUrl: String = OVMF_CODE_URL,
        varsUrl: String = OVMF_VARS_URL,
        forceRefresh: Boolean = false,
        onProgress: (DownloadProgress) -> Unit = {}
    ): DownloadResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            val existing = locator.prepareFirmwareFiles()
            if (existing != null &&
                isValidUefiImage(existing.ovmfCode) &&
                isValidUefiImage(existing.ovmfVars)
            ) {
                val total = existing.ovmfCode.length() + existing.ovmfVars.length()
                onProgress(
                    DownloadProgress(
                        stage = "Verified cached UEFI firmware (${existing.ovmfCode.name})",
                        downloadedBytes = total,
                        totalBytes = total,
                        fraction = 1f,
                        bytesPerSec = 0L
                    )
                )
                return@withContext DownloadResult.AlreadyCached(
                    detail = "UEFI firmware (${existing.ovmfCode.name} + ${existing.ovmfVars.name}) is cached for offline use.",
                    totalBytes = total
                )
            }
        }

        val effectiveCodeUrl = codeUrl.trim().takeIf { it.startsWith("https://") } ?: OVMF_CODE_URL
        val effectiveVarsUrl = varsUrl.trim().takeIf { it.startsWith("https://") } ?: OVMF_VARS_URL

        val fwDir = File(context.filesDir, "firmware")
        if (!fwDir.exists() && !fwDir.mkdirs()) {
            return@withContext DownloadResult.Failed("Unable to create ${fwDir.absolutePath}")
        }

        val codeTarget = File(fwDir, "OVMF_CODE.fd")
        val varsTarget = File(fwDir, "OVMF_VARS.fd")

        try {
            var totalDownloaded = 0L
            if (forceRefresh || !codeTarget.exists() || !isValidUefiImage(codeTarget)) {
                val res = downloadWithProgress(
                    urlStr = effectiveCodeUrl,
                    target = codeTarget,
                    label = "Downloading EDK2 x64 OVMF_CODE.fd",
                    verifyUefi = true,
                    onProgress = onProgress
                )
                totalDownloaded += res.bytes
            } else {
                totalDownloaded += codeTarget.length()
            }

            if (forceRefresh || !varsTarget.exists() || !isValidUefiImage(varsTarget)) {
                val res = downloadWithProgress(
                    urlStr = effectiveVarsUrl,
                    target = varsTarget,
                    label = "Downloading EDK2 x64 OVMF_VARS.fd",
                    verifyUefi = true,
                    onProgress = onProgress
                )
                totalDownloaded += res.bytes
            } else {
                totalDownloaded += varsTarget.length()
            }

            onProgress(
                DownloadProgress(
                    stage = "UEFI firmware verified offline",
                    downloadedBytes = totalDownloaded,
                    totalBytes = totalDownloaded,
                    fraction = 1f,
                    bytesPerSec = 0L
                )
            )
            DownloadResult.Downloaded(
                detail = "Downloaded and verified UEFI firmware for offline use in ${fwDir.name}/.",
                totalBytes = totalDownloaded,
                localFile = codeTarget
            )
        } catch (e: Exception) {
            DownloadResult.Failed(
                "Offline firmware download failed: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    suspend fun downloadQemuPackageBundle(
        packageUrl: String,
        versionLabel: String,
        onProgress: (DownloadProgress) -> Unit = {}
    ): DownloadResult = withContext(Dispatchers.IO) {
        val cleanUrl = packageUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext DownloadResult.Failed(
                "Online update manifest does not specify an HTTPS QEMU package URL."
            )
        }

        val downloadDir = File(context.filesDir, "qemu_downloads")
        if (!downloadDir.exists() && !downloadDir.mkdirs()) {
            return@withContext DownloadResult.Failed("Unable to create ${downloadDir.absolutePath}")
        }

        val safeFileName = cleanUrl.substringAfterLast('/')
            .substringBefore('?')
            .replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            .ifBlank { "qemu_package_${versionLabel.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")}.bin" }
            .take(80)
        val target = File(downloadDir, safeFileName)

        try {
            val result = downloadWithProgress(
                urlStr = cleanUrl,
                target = target,
                label = "Downloading $versionLabel ($safeFileName)",
                verifyUefi = false,
                onProgress = onProgress
            )
            DownloadResult.Downloaded(
                detail = String.format(
                    Locale.US,
                    "Saved %s (%.2f MB, SHA-256 %s...)",
                    target.name,
                    result.bytes / (1024.0 * 1024.0),
                    result.sha256.take(12)
                ),
                totalBytes = result.bytes,
                sha256 = result.sha256,
                localFile = target
            )
        } catch (e: Exception) {
            DownloadResult.Failed(
                "QEMU package download failed: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private data class StreamedResult(val bytes: Long, val sha256: String)

    private fun downloadWithProgress(
        urlStr: String,
        target: File,
        label: String,
        verifyUefi: Boolean,
        onProgress: (DownloadProgress) -> Unit
    ): StreamedResult {
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        if (tempFile.exists()) tempFile.delete()

        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 45_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Windroid11-Android/1.0")
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes: Long
        var downloaded = 0L

        try {
            val status = conn.responseCode
            if (status !in 200..299) {
                error("HTTP $status fetching ${target.name}")
            }
            totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: -1L
            val startNanos = System.nanoTime()
            var lastEmitNanos = 0L
            val buffer = ByteArray(32 * 1024)

            onProgress(
                DownloadProgress(
                    stage = "$label...",
                    downloadedBytes = 0L,
                    totalBytes = totalBytes,
                    fraction = if (totalBytes > 0L) 0f else null,
                    bytesPerSec = 0L
                )
            )

            conn.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read

                        val now = System.nanoTime()
                        if (now - lastEmitNanos >= 80_000_000L) {
                            lastEmitNanos = now
                            val elapsedSec = ((now - startNanos).coerceAtLeast(1L)) / 1_000_000_000.0
                            val speed = (downloaded / elapsedSec).toLong()
                            val fraction = if (totalBytes > 0L) {
                                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            onProgress(
                                DownloadProgress(
                                    stage = label,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                    fraction = fraction,
                                    bytesPerSec = speed
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        if (verifyUefi && !isValidUefiImage(tempFile)) {
            tempFile.delete()
            error("Downloaded ${target.name} failed EFI firmware volume verification (_FVH header missing).")
        }

        if (target.exists()) target.delete()
        if (!tempFile.renameTo(target)) {
            tempFile.copyTo(target, overwrite = true)
            tempFile.delete()
        }

        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        onProgress(
            DownloadProgress(
                stage = "$label complete",
                downloadedBytes = downloaded,
                totalBytes = downloaded,
                fraction = 1f,
                bytesPerSec = 0L
            )
        )
        return StreamedResult(bytes = downloaded, sha256 = sha256)
    }

    companion object {
        const val OVMF_CODE_URL =
            "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_CODE.fd"
        const val OVMF_VARS_URL =
            "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_VARS.fd"
        const val DEFAULT_QEMU_RELEASE_URL =
            "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF.fd"

        fun isValidUefiImage(file: File): Boolean {
            if (!file.exists() || file.length() < 128L * 1024L) return false
            return try {
                val inspectLen = minOf(file.length(), 128L * 1024L).toInt()
                val bytes = ByteArray(inspectLen)
                RandomAccessFile(file, "r").use { raf ->
                    raf.readFully(bytes)
                }
                val marker = "_FVH".toByteArray(StandardCharsets.US_ASCII)
                for (i in 0..(bytes.size - marker.size)) {
                    if (bytes[i] == marker[0] &&
                        bytes[i + 1] == marker[1] &&
                        bytes[i + 2] == marker[2] &&
                        bytes[i + 3] == marker[3]
                    ) {
                        return true
                    }
                }
                false
            } catch (_: Exception) {
                false
            }
        }
    }
}
