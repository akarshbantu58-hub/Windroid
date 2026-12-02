package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Downloads non-executable EDK2 OVMF UEFI firmware images (`OVMF_CODE.fd` & `OVMF_VARS.fd`)
 * into `filesDir/firmware/` once and caches them permanently for offline VM operation.
 *
 * Note: Native ARM64 executable binaries (`libqemu-system-x86_64.so`) cannot be executed from
 * writable `filesDir` on Android 10–16 (`targetSdk 36` SELinux W^X blocks `execve` on `app_data_file`),
 * so native executables must be packaged in `jniLibs/arm64-v8a/` (`nativeLibraryDir`).
 */
class FirmwareDownloadManager(
    private val context: Context,
    private val locator: QemuRuntimeLocator = QemuRuntimeLocator(context)
) {

    sealed class DownloadResult {
        data class AlreadyCached(val detail: String) : DownloadResult()
        data class Downloaded(val detail: String) : DownloadResult()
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

    suspend fun ensureOfflineFirmware(
        onProgress: (String) -> Unit = {}
    ): DownloadResult = withContext(Dispatchers.IO) {
        // 1. Extract bundled APK assets or verify existing offline cache first
        val existing = locator.prepareFirmwareFiles()
        if (existing != null &&
            isValidUefiImage(existing.ovmfCode) &&
            isValidUefiImage(existing.ovmfVars)
        ) {
            return@withContext DownloadResult.AlreadyCached(
                "UEFI firmware (${existing.ovmfCode.name} + ${existing.ovmfVars.name}) is cached for offline use."
            )
        }

        val fwDir = File(context.filesDir, "firmware")
        if (!fwDir.exists() && !fwDir.mkdirs()) {
            return@withContext DownloadResult.Failed("Unable to create ${fwDir.absolutePath}")
        }

        val codeTarget = File(fwDir, "OVMF_CODE.fd")
        val varsTarget = File(fwDir, "OVMF_VARS.fd")

        try {
            if (!codeTarget.exists() || !isValidUefiImage(codeTarget)) {
                onProgress("Downloading EDK2 x64 OVMF_CODE.fd (~3.6 MB)...")
                downloadAndValidate(OVMF_CODE_URL, codeTarget)
            }
            if (!varsTarget.exists() || !isValidUefiImage(varsTarget)) {
                onProgress("Downloading EDK2 x64 OVMF_VARS.fd (~540 KB)...")
                downloadAndValidate(OVMF_VARS_URL, varsTarget)
            }
            DownloadResult.Downloaded(
                "Downloaded and verified UEFI firmware for offline use in ${fwDir.name}/."
            )
        } catch (e: Exception) {
            DownloadResult.Failed(
                "Offline firmware download failed: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun downloadAndValidate(urlStr: String, target: File) {
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        if (tempFile.exists()) tempFile.delete()

        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Windroid11-Android/1.0")
        }

        try {
            val status = conn.responseCode
            if (status !in 200..299) {
                error("HTTP $status fetching ${target.name}")
            }
            conn.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
        } finally {
            conn.disconnect()
        }

        if (!isValidUefiImage(tempFile)) {
            tempFile.delete()
            error("Downloaded ${target.name} failed EFI firmware volume verification (_FVH header missing).")
        }

        if (target.exists()) target.delete()
        if (!tempFile.renameTo(target)) {
            tempFile.copyTo(target, overwrite = true)
            tempFile.delete()
        }
    }

    companion object {
        const val OVMF_CODE_URL =
            "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_CODE.fd"
        const val OVMF_VARS_URL =
            "https://raw.githubusercontent.com/retrage/edk2-nightly/master/bin/RELEASEX64_OVMF_VARS.fd"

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
