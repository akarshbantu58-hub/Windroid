package com.example.engine

import androidx.compose.ui.graphics.ImageBitmap
import com.example.domain.model.BootPriority
import com.example.domain.model.DisplayResolution
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.LogLevel
import com.example.domain.model.TouchInputMode
import com.example.domain.model.VmPowerState
import com.example.domain.model.WindroidSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Documented Native QEMU / QubeVM Engine Contract.
 *
 * The Android Kotlin/JNI/Process virtualization backend implements this interface to wire
 * `qemu-system-x86_64` (TCG on ARM64), OVMF UEFI firmware, virtual storage,
 * framebuffer streaming (VNC/Surface), and HID keyboard/mouse injection
 * into the WINDROID-11 companion UI.
 */
interface VmEngineBridge {
    val telemetry: StateFlow<VmEngineTelemetry>
    val framebuffer: StateFlow<ImageBitmap?>
    val engineLogs: Flow<Pair<LogLevel, String>>

    /** Returns true only if the native QEMU binary/library and OVMF assets are linked. */
    fun probeEngineAvailability(): EngineProbeResult

    /** Validates and builds the exact QEMU argument list for the current configuration. */
    fun buildPlannedQemuCommand(
        settings: WindroidSettings,
        iso: IsoInspectionResult
    ): List<String>

    suspend fun startVm(config: VmLaunchRequest): EngineActionResult
    suspend fun pauseVm(): EngineActionResult
    suspend fun resumeVm(): EngineActionResult
    suspend fun restartVm(): EngineActionResult
    suspend fun shutdownVm(force: Boolean): EngineActionResult

    fun sendKeyEvent(event: GuestKeyEvent): EngineActionResult
    fun sendPointerEvent(event: GuestPointerEvent): EngineActionResult
}

data class VmLaunchRequest(
    val settings: WindroidSettings,
    val iso: IsoInspectionResult,
    val ovmfCodePath: String,
    val ovmfVarsPath: String,
    val diskImagePath: String,
    val qemuArgs: List<String>
)

data class VmEngineTelemetry(
    val connectionState: EngineConnectionState = EngineConnectionState.DISCONNECTED,
    val powerState: VmPowerState = VmPowerState.STOPPED,
    val engineVersion: String = "Not Linked (Companion UI Mode)",
    val framebufferConnected: Boolean = false,
    val guestResolution: DisplayResolution = DisplayResolution.WXGA_1280x800,
    val lastErrorCode: String? = null,
    val lastErrorDetail: String? = null
)

data class EngineProbeResult(
    val isNativeEngineLinked: Boolean,
    val missingComponents: List<String>,
    val summary: String,
    val qemuBinaryPath: String? = null,
    val ovmfCodeReady: Boolean = false,
    val ovmfVarsReady: Boolean = false
)

sealed class EngineActionResult {
    data class Success(val message: String) : EngineActionResult()
    data class Failure(
        val code: String,
        val message: String,
        val remediation: String
    ) : EngineActionResult()
}

data class GuestKeyEvent(
    val keyLabel: String,
    val linuxKeyCode: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val win: Boolean = false
)

data class GuestPointerEvent(
    val normalizedX: Float,
    val normalizedY: Float,
    val mode: TouchInputMode,
    val action: PointerAction,
    val button: PointerButton = PointerButton.LEFT
)

enum class PointerAction {
    MOVE,
    DOWN,
    UP,
    CLICK,
    RIGHT_CLICK
}

enum class PointerButton {
    LEFT,
    RIGHT
}

/**
 * Honest fallback implementation used in tests or when no native engine is supplied.
 */
class DisconnectedNativeEngineBridge : VmEngineBridge {

    private val _telemetry = MutableStateFlow(
        VmEngineTelemetry(
            connectionState = EngineConnectionState.DISCONNECTED,
            powerState = VmPowerState.STOPPED,
            engineVersion = "Unlinked — Companion UI Only",
            framebufferConnected = false
        )
    )
    override val telemetry: StateFlow<VmEngineTelemetry> = _telemetry.asStateFlow()

    private val _framebuffer = MutableStateFlow<ImageBitmap?>(null)
    override val framebuffer: StateFlow<ImageBitmap?> = _framebuffer.asStateFlow()

    override val engineLogs: Flow<Pair<LogLevel, String>> = emptyFlow()

    override fun probeEngineAvailability(): EngineProbeResult {
        return EngineProbeResult(
            isNativeEngineLinked = false,
            missingComponents = listOf(
                "libqemu-system-x86_64.so in jniLibs/arm64-v8a",
                "OVMF_CODE.fd & writable OVMF_VARS.fd UEFI firmware assets"
            ),
            summary = "Native Android QEMU engine is not connected in this companion build."
        )
    }

    override fun buildPlannedQemuCommand(
        settings: WindroidSettings,
        iso: IsoInspectionResult
    ): List<String> {
        val isoBootIndex = if (settings.bootPriority == BootPriority.ISO_FIRST) 0 else 1
        val diskBootIndex = if (settings.bootPriority == BootPriority.ISO_FIRST) 1 else 0
        val isoSource = if (iso.isSelected) iso.uriString else "<NO_ISO_SELECTED>"

        return listOf(
            "qemu-system-x86_64",
            "-machine", "q35,accel=tcg",
            "-cpu", "qemu64,+ssse3,+sse4.1,+sse4.2,+popcnt,+cx16,+lahf_lm",
            "-smp", "cores=${settings.cpuCores}",
            "-m", "${settings.ramMb}M",
            "-rtc", "base=localtime",
            "-drive", "if=pflash,format=raw,readonly=on,file=OVMF_CODE.fd",
            "-drive", "if=pflash,format=raw,file=OVMF_VARS.fd",
            "-device", "ich9-ahci,id=ahci",
            "-drive", "id=hd0,if=none,format=qcow2,file=${settings.virtualDiskPath}",
            "-device", "ide-hd,drive=hd0,bus=ahci.0,bootindex=$diskBootIndex",
            "-drive", "id=cd0,if=none,media=cdrom,readonly=on,file=$isoSource",
            "-device", "ide-cd,drive=cd0,bus=ahci.1,bootindex=$isoBootIndex",
            "-device", "ramfb",
            "-device", "qemu-xhci",
            "-device", "usb-kbd",
            "-device", "usb-tablet",
            "-display", "vnc=127.0.0.1:0"
        )
    }

    override suspend fun startVm(config: VmLaunchRequest): EngineActionResult {
        val errorMsg = "Cannot start VM: native QEMU/QubeVM JNI engine is not linked in this APK."
        _telemetry.value = _telemetry.value.copy(
            connectionState = EngineConnectionState.DISCONNECTED,
            powerState = VmPowerState.ERROR,
            framebufferConnected = false,
            lastErrorCode = "ERR_NATIVE_ENGINE_MISSING",
            lastErrorDetail = errorMsg
        )
        return EngineActionResult.Failure(
            code = "ERR_NATIVE_ENGINE_MISSING",
            message = errorMsg,
            remediation = "Bundle ARM64 libqemu-system-x86_64.so in app/src/main/jniLibs/arm64-v8a/ and OVMF_CODE.fd/OVMF_VARS.fd in assets/firmware/."
        )
    }

    override suspend fun pauseVm(): EngineActionResult = notRunningFailure("pause")
    override suspend fun resumeVm(): EngineActionResult = notRunningFailure("resume")
    override suspend fun restartVm(): EngineActionResult = notRunningFailure("restart")

    override suspend fun shutdownVm(force: Boolean): EngineActionResult {
        _telemetry.value = _telemetry.value.copy(
            powerState = VmPowerState.STOPPED,
            framebufferConnected = false
        )
        return EngineActionResult.Success("VM state reset to Stopped (native engine was disconnected).")
    }

    override fun sendKeyEvent(event: GuestKeyEvent): EngineActionResult {
        return EngineActionResult.Failure(
            code = "ERR_DISPLAY_DISCONNECTED",
            message = "Key '${event.keyLabel}' queued locally only — guest display is disconnected.",
            remediation = "Attach a real QEMU VNC/HID bridge to forward scancodes to the guest."
        )
    }

    override fun sendPointerEvent(event: GuestPointerEvent): EngineActionResult {
        return EngineActionResult.Failure(
            code = "ERR_DISPLAY_DISCONNECTED",
            message = "Pointer event (${event.action}) not sent — guest display is disconnected.",
            remediation = "Attach a real QEMU framebuffer & usb-tablet input bridge."
        )
    }

    private fun notRunningFailure(action: String): EngineActionResult.Failure {
        return EngineActionResult.Failure(
            code = "ERR_NATIVE_ENGINE_MISSING",
            message = "Cannot $action VM: native QEMU engine is disconnected.",
            remediation = "Connect a native VmEngineBridge implementation and start a valid VM session first."
        )
    }
}
