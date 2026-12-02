package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import com.example.domain.model.CheckStatus
import com.example.domain.model.HostSystemInfo
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.PreflightCheck
import com.example.domain.model.ValidationFeedback
import com.example.domain.model.WindroidSettings
import com.example.engine.EngineProbeResult
import java.util.Locale

class HostSystemInspector(private val context: Context) {

    fun inspectHost(): HostSystemInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)

        val statFs = StatFs(context.filesDir.absolutePath)
        val totalStorageBytes = statFs.totalBytes
        val availStorageBytes = statFs.availableBytes

        return HostSystemInfo(
            manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
            },
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            abis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            hostCpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            lowMemory = memInfo.lowMemory,
            totalStorageBytes = totalStorageBytes,
            availStorageBytes = availStorageBytes
        )
    }

    companion object {
        const val WIN11_MIN_RAM_MB = 4096
        const val WIN11_MIN_STORAGE_GB = 64

        fun validateSettings(
            settings: WindroidSettings,
            host: HostSystemInfo
        ): ValidationFeedback {
            val ramWarning = when {
                settings.ramMb > host.availRamMb ->
                    "Requested ${settings.ramMb} MB exceeds current free host RAM (${host.availRamMb} MB). Android Low Memory Killer will likely terminate QEMU."
                settings.ramMb > host.safeMaxGuestRamMb ->
                    "Requested ${settings.ramMb} MB leaves minimal headroom for Android 16 (${host.availRamMb} MB free). Safe limit is ~${host.safeMaxGuestRamMb} MB."
                settings.ramMb < WIN11_MIN_RAM_MB ->
                    "Safe for host stability, but below Windows 11's 4096 MB official minimum."
                else -> null
            }

            val cpuWarning = when {
                settings.cpuCores > host.hostCpuCores ->
                    "Requested ${settings.cpuCores} vCPUs exceeds ${host.hostCpuCores} physical host cores."
                settings.cpuCores < 2 ->
                    "Windows 11 x64 requires at least 2 CPU cores."
                else -> null
            }

            val availGb = host.availStorageGb
            val diskWarning = when {
                availGb < 4.0 ->
                    String.format(
                        Locale.US,
                        "Critically low host storage: %.2f GB free. Cannot store both a ~3 GB Windows ISO and an expanding virtual disk.",
                        availGb
                    )
                settings.virtualDiskSizeGb > availGb ->
                    String.format(
                        Locale.US,
                        "Configured %d GB virtual disk exceeds %.1f GB free internal storage (only dynamic qcow2 allocation fits partially).",
                        settings.virtualDiskSizeGb,
                        availGb
                    )
                settings.virtualDiskSizeGb < WIN11_MIN_STORAGE_GB ->
                    "Configured ${settings.virtualDiskSizeGb} GB disk is below Microsoft's 64 GB minimum for Windows 11."
                else -> null
            }

            val compatSummary = buildString {
                append("Host: ${host.totalRamMb} MB RAM (${host.availRamMb} MB free), ")
                append(String.format(Locale.US, "%.1f GB free storage. ", availGb))
                if (host.totalRamMb <= 4500 || availGb < 20.0) {
                    append("Full Windows 11 x64 installation is constrained by host RAM/storage.")
                } else {
                    append("Host meets baseline headroom for experimental TCG virtualization.")
                }
            }

            return ValidationFeedback(
                ramWarning = ramWarning,
                cpuWarning = cpuWarning,
                diskWarning = diskWarning,
                win11CompatibilitySummary = compatSummary
            )
        }

        fun buildPreflightChecks(
            settings: WindroidSettings,
            host: HostSystemInfo,
            iso: IsoInspectionResult,
            engineProbe: EngineProbeResult
        ): List<PreflightCheck> {
            val checks = mutableListOf<PreflightCheck>()

            checks += if (engineProbe.isNativeEngineLinked) {
                PreflightCheck(
                    title = "Native QEMU Engine",
                    status = CheckStatus.PASS,
                    detail = engineProbe.summary
                )
            } else {
                PreflightCheck(
                    title = "Native QEMU Engine",
                    status = CheckStatus.FAIL,
                    detail = engineProbe.summary
                )
            }

            checks += when {
                !iso.isSelected -> PreflightCheck(
                    title = "Windows ISO Media",
                    status = CheckStatus.FAIL,
                    detail = "No .iso installer selected."
                )
                !iso.isReadable -> PreflightCheck(
                    title = "Windows ISO Media",
                    status = CheckStatus.FAIL,
                    detail = "Selected ISO URI is not readable. Re-pick via Android file picker."
                )
                !iso.hasIso9660Magic -> PreflightCheck(
                    title = "Windows ISO Media",
                    status = CheckStatus.WARN,
                    detail = "Readable file, but ISO-9660 signature (CD001) was not detected at sector 16."
                )
                !iso.hasElToritoBootCatalog -> PreflightCheck(
                    title = "Windows ISO Media",
                    status = CheckStatus.WARN,
                    detail = "ISO-9660 valid (${iso.volumeId.ifBlank { "unlabeled" }}), but El Torito boot record not found at sector 17."
                )
                else -> PreflightCheck(
                    title = "Windows ISO Media",
                    status = CheckStatus.PASS,
                    detail = "Readable ISO-9660 + El Torito boot catalog (${iso.volumeId.ifBlank { iso.displayName }})."
                )
            }

            checks += when {
                settings.ramMb > host.availRamMb -> PreflightCheck(
                    title = "Guest RAM Headroom",
                    status = CheckStatus.FAIL,
                    detail = "${settings.ramMb} MB requested > ${host.availRamMb} MB free on Android."
                )
                settings.ramMb > host.safeMaxGuestRamMb -> PreflightCheck(
                    title = "Guest RAM Headroom",
                    status = CheckStatus.WARN,
                    detail = "${settings.ramMb} MB leaves tight Android headroom (safe <= ${host.safeMaxGuestRamMb} MB)."
                )
                else -> PreflightCheck(
                    title = "Guest RAM Headroom",
                    status = CheckStatus.PASS,
                    detail = "${settings.ramMb} MB fits within ${host.availRamMb} MB free RAM (note: below Win11 4 GB spec if < 4096 MB)."
                )
            }

            val availGb = host.availStorageGb
            checks += when {
                availGb < 4.0 -> PreflightCheck(
                    title = "Internal Storage Headroom",
                    status = CheckStatus.FAIL,
                    detail = String.format(Locale.US, "Only %.2f GB free on device storage.", availGb)
                )
                availGb < 20.0 -> PreflightCheck(
                    title = "Internal Storage Headroom",
                    status = CheckStatus.WARN,
                    detail = String.format(Locale.US, "%.1f GB free; Windows 11 setup needs 20–64 GB.", availGb)
                )
                else -> PreflightCheck(
                    title = "Internal Storage Headroom",
                    status = CheckStatus.PASS,
                    detail = String.format(Locale.US, "%.1f GB free on internal storage.", availGb)
                )
            }

            return checks
        }
    }
}
