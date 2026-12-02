package com.example.domain.model

enum class ThemeMode(val label: String) {
    DARK("Dark (Fluent Midnight)"),
    LIGHT("Light (Mica Daylight)"),
    SYSTEM("Follow System")
}

enum class VmPowerState(val label: String) {
    STOPPED("Stopped"),
    STARTING("Starting"),
    RUNNING("Running"),
    PAUSED("Paused"),
    ERROR("Error")
}

enum class EngineConnectionState(val label: String) {
    DISCONNECTED("Native Engine Disconnected"),
    READY("Native Engine Ready"),
    ACTIVE("Native Session Active"),
    FAULTED("Engine Fault")
}

enum class DisplayResolution(
    val label: String,
    val widthPx: Int,
    val heightPx: Int
) {
    HD_1280x720("1280 × 720 (HD)", 1280, 720),
    WXGA_1280x800("1280 × 800 (16:10 Tablet)", 1280, 800),
    HD_PLUS_1600x900("1600 × 900 (HD+)", 1600, 900),
    FHD_1920x1080("1920 × 1080 (Full HD)", 1920, 1080)
}

enum class ScreenScalingMode(val label: String, val description: String) {
    FIT("Fit Aspect Ratio", "Preserves guest aspect ratio with zero cropping"),
    FILL("Fill Viewport", "Stretches to fill guest display surface"),
    PIXEL_1_TO_1("1:1 Native Pixels", "Sharp unscaled pixels when viewport permits")
}

enum class TouchInputMode(val label: String, val description: String) {
    DIRECT_TOUCH("Direct Touch", "Tap screen coordinates directly as tablet pointer"),
    TRACKPAD("Relative Trackpad", "Drag to move cursor smoothly, tap to left-click")
}

enum class BootPriority(val label: String, val summary: String) {
    ISO_FIRST("Optical Installer First (DVD → Disk)", "Recommended during Windows Setup"),
    DISK_FIRST("Virtual Hard Disk First (Disk → DVD)", "Use after Windows Setup copies files")
}

data class DiscoveredIsoItem(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val folderLabel: String
)

data class IsoInspectionResult(
    val uriString: String = "",
    val displayName: String = "",
    val sizeBytes: Long = 0L,
    val isReadable: Boolean = false,
    val hasPersistablePermission: Boolean = false,
    val hasIso9660Magic: Boolean = false,
    val volumeId: String = "",
    val hasElToritoBootCatalog: Boolean = false,
    val statusMessage: String = "No Windows ISO selected"
) {
    val isSelected: Boolean get() = uriString.isNotBlank()
}

data class HostSystemInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val abis: List<String>,
    val hostCpuCores: Int,
    val totalRamMb: Int,
    val availRamMb: Int,
    val lowMemory: Boolean,
    val totalStorageBytes: Long,
    val availStorageBytes: Long
) {
    val safeMaxGuestRamMb: Int
        get() = ((availRamMb * 0.65f).toInt() / 128 * 128).coerceIn(512, 4096)

    val availStorageGb: Double
        get() = availStorageBytes / (1024.0 * 1024.0 * 1024.0)

    val totalStorageGb: Double
        get() = totalStorageBytes / (1024.0 * 1024.0 * 1024.0)

    val isArm64Host: Boolean
        get() = abis.any { it.equals("arm64-v8a", ignoreCase = true) }
}

data class WindroidSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val ramMb: Int = 1024,
    val cpuCores: Int = 2,
    val virtualDiskSizeGb: Int = 32,
    val virtualDiskPath: String = "vm/windows11_x64.qcow2",
    val displayResolution: DisplayResolution = DisplayResolution.WXGA_1280x800,
    val screenScaling: ScreenScalingMode = ScreenScalingMode.FIT,
    val showFunctionKeys: Boolean = true,
    val stickyModifiers: Boolean = true,
    val keyboardHaptics: Boolean = true,
    val touchInputMode: TouchInputMode = TouchInputMode.DIRECT_TOUCH,
    val tapToClick: Boolean = true,
    val pointerSensitivity: Float = 1.0f,
    val bootPriority: BootPriority = BootPriority.ISO_FIRST,
    val selectedIsoUri: String = "",
    val selectedIsoName: String = "",
    val selectedIsoSizeBytes: Long = 0L,
    val isoFolderUri: String = "",
    val isoFolderLabel: String = "",
    val autoScanIsoOnStartup: Boolean = true,
    val notificationsEnabled: Boolean = true
)

enum class LogLevel(val badge: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR")
}

data class DiagnosticLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val source: String,
    val message: String
)

enum class CheckStatus {
    PASS,
    WARN,
    FAIL
}

data class PreflightCheck(
    val title: String,
    val status: CheckStatus,
    val detail: String
)

data class ValidationFeedback(
    val ramWarning: String? = null,
    val cpuWarning: String? = null,
    val diskWarning: String? = null,
    val win11CompatibilitySummary: String = ""
)
