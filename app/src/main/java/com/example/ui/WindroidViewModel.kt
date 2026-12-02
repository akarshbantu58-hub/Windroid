package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.HostSystemInspector
import com.example.data.IsoDocumentManager
import com.example.data.WindroidSettingsRepository
import com.example.domain.model.BootPriority
import com.example.domain.model.CheckStatus
import com.example.domain.model.DiagnosticLogEntry
import com.example.domain.model.DisplayResolution
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.HostSystemInfo
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.LogLevel
import com.example.domain.model.PreflightCheck
import com.example.domain.model.ScreenScalingMode
import com.example.domain.model.ThemeMode
import com.example.domain.model.TouchInputMode
import com.example.domain.model.ValidationFeedback
import com.example.domain.model.VmPowerState
import com.example.domain.model.WindroidSettings
import com.example.engine.DisconnectedNativeEngineBridge
import com.example.engine.EngineActionResult
import com.example.engine.EngineProbeResult
import com.example.engine.GuestKeyEvent
import com.example.engine.GuestPointerEvent
import com.example.engine.PointerAction
import com.example.engine.VmEngineBridge
import com.example.engine.VmLaunchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class ModifierStates(
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val win: Boolean = false
)

data class WindroidUiState(
    val isLoading: Boolean = true,
    val settings: WindroidSettings = WindroidSettings(),
    val hostInfo: HostSystemInfo = HostSystemInfo(
        manufacturer = "",
        model = "",
        device = "",
        androidRelease = "",
        sdkInt = 0,
        abis = emptyList(),
        hostCpuCores = 2,
        totalRamMb = 4096,
        availRamMb = 1024,
        lowMemory = false,
        totalStorageBytes = 0L,
        availStorageBytes = 0L
    ),
    val isoResult: IsoInspectionResult = IsoInspectionResult(),
    val isInspectingIso: Boolean = false,
    val engineProbe: EngineProbeResult = EngineProbeResult(false, emptyList(), ""),
    val powerState: VmPowerState = VmPowerState.STOPPED,
    val connectionState: EngineConnectionState = EngineConnectionState.DISCONNECTED,
    val framebufferConnected: Boolean = false,
    val lastErrorTitle: String? = null,
    val lastErrorDetail: String? = null,
    val lastErrorRemediation: String? = null,
    val validation: ValidationFeedback = ValidationFeedback(),
    val preflightChecks: List<PreflightCheck> = emptyList(),
    val plannedQemuCommand: List<String> = emptyList(),
    val logs: List<DiagnosticLogEntry> = emptyList(),
    val logFilter: LogLevel? = null,
    val modifierStates: ModifierStates = ModifierStates(),
    val lastInputSummary: String = "No guest input dispatched yet.",
    val statusBannerMessage: String? = null
)

class WindroidViewModel(
    application: Application,
    private val settingsRepository: WindroidSettingsRepository = WindroidSettingsRepository(application),
    private val hostInspector: HostSystemInspector = HostSystemInspector(application),
    private val isoManager: IsoDocumentManager = IsoDocumentManager(application),
    private val engineBridge: VmEngineBridge = DisconnectedNativeEngineBridge()
) : AndroidViewModel(application) {

    private val logIdGen = AtomicLong(1L)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _uiState = MutableStateFlow(WindroidUiState())
    val uiState: StateFlow<WindroidUiState> = _uiState.asStateFlow()

    init {
        initializeApp()
    }

    private fun initializeApp() {
        val host = hostInspector.inspectHost()
        val probe = engineBridge.probeEngineAvailability()
        _uiState.update {
            it.copy(
                hostInfo = host,
                engineProbe = probe
            )
        }
        appendLog(
            LogLevel.INFO,
            "Host",
            "Detected ${host.manufacturer} ${host.model} (Android ${host.androidRelease} / SDK ${host.sdkInt}, ABIs=${host.abis.joinToString()})"
        )
        appendLog(
            if (probe.isNativeEngineLinked) LogLevel.INFO else LogLevel.WARN,
            "EngineBridge",
            probe.summary
        )

        viewModelScope.launch {
            engineBridge.telemetry.collect { telemetry ->
                _uiState.update { state ->
                    state.copy(
                        connectionState = telemetry.connectionState,
                        powerState = telemetry.powerState,
                        framebufferConnected = telemetry.framebufferConnected
                    )
                }
            }
        }

        viewModelScope.launch {
            var didRevalidateInitialUri = false
            settingsRepository.settingsFlow.collect { settings ->
                val latestHost = hostInspector.inspectHost()
                val currentIso = _uiState.value.isoResult
                val syncedIso = if (settings.selectedIsoUri.isBlank()) {
                    IsoInspectionResult()
                } else {
                    currentIso
                }
                val validation = HostSystemInspector.validateSettings(settings, latestHost)
                val checks = HostSystemInspector.buildPreflightChecks(
                    settings = settings,
                    host = latestHost,
                    iso = syncedIso,
                    engineProbe = probe
                )
                val qemuArgs = engineBridge.buildPlannedQemuCommand(settings, syncedIso)

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        settings = settings,
                        hostInfo = latestHost,
                        isoResult = syncedIso,
                        validation = validation,
                        preflightChecks = checks,
                        plannedQemuCommand = qemuArgs
                    )
                }

                if (!didRevalidateInitialUri && settings.selectedIsoUri.isNotBlank()) {
                    didRevalidateInitialUri = true
                    revalidateSavedIso(settings.selectedIsoUri)
                }
            }
        }
    }

    fun refreshHostTelemetry() {
        val host = hostInspector.inspectHost()
        val probe = engineBridge.probeEngineAvailability()
        _uiState.update { state ->
            val validation = HostSystemInspector.validateSettings(state.settings, host)
            val checks = HostSystemInspector.buildPreflightChecks(
                settings = state.settings,
                host = host,
                iso = state.isoResult,
                engineProbe = probe
            )
            state.copy(
                hostInfo = host,
                engineProbe = probe,
                validation = validation,
                preflightChecks = checks
            )
        }
        appendLog(
            LogLevel.INFO,
            "Host",
            "Telemetry refreshed: ${host.availRamMb}/${host.totalRamMb} MB RAM free, ${String.format(Locale.US, "%.2f", host.availStorageGb)} GB storage free."
        )
    }

    fun onIsoSelected(uri: Uri?) {
        if (uri == null) {
            appendLog(LogLevel.INFO, "ISO", "Document picker dismissed without selecting a file.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingIso = true) }
            appendLog(LogLevel.INFO, "ISO", "Inspecting selected document URI...")
            val result = isoManager.inspectAndPersistUri(uri)
            settingsRepository.updateSettings {
                it.copy(
                    selectedIsoUri = result.uriString,
                    selectedIsoName = result.displayName,
                    selectedIsoSizeBytes = result.sizeBytes
                )
            }
            updateIsoState(result)
            val level = when {
                !result.isReadable -> LogLevel.ERROR
                !result.hasIso9660Magic || !result.hasElToritoBootCatalog -> LogLevel.WARN
                else -> LogLevel.INFO
            }
            appendLog(level, "ISO", result.statusMessage)
        }
    }

    private fun revalidateSavedIso(uriString: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingIso = true) }
            val result = isoManager.revalidateSavedUri(uriString)
            updateIsoState(result)
            appendLog(
                if (result.isReadable) LogLevel.INFO else LogLevel.WARN,
                "ISO",
                "Saved ISO check: ${result.statusMessage}"
            )
        }
    }

    fun clearSelectedIso() {
        viewModelScope.launch {
            settingsRepository.updateSettings {
                it.copy(
                    selectedIsoUri = "",
                    selectedIsoName = "",
                    selectedIsoSizeBytes = 0L
                )
            }
            updateIsoState(IsoInspectionResult())
            appendLog(LogLevel.INFO, "ISO", "Cleared selected ISO reference (virtual hard disk preserved).")
        }
    }

    private fun updateIsoState(result: IsoInspectionResult) {
        _uiState.update { state ->
            val checks = HostSystemInspector.buildPreflightChecks(
                settings = state.settings,
                host = state.hostInfo,
                iso = result,
                engineProbe = state.engineProbe
            )
            val qemuArgs = engineBridge.buildPlannedQemuCommand(state.settings, result)
            state.copy(
                isInspectingIso = false,
                isoResult = result,
                preflightChecks = checks,
                plannedQemuCommand = qemuArgs
            )
        }
    }

    fun startVm() {
        viewModelScope.launch {
            refreshHostTelemetry()
            val state = _uiState.value
            appendLog(LogLevel.INFO, "VM", "Running pre-flight validation before VM launch...")

            val failingChecks = state.preflightChecks.filter { it.status == CheckStatus.FAIL }
            if (failingChecks.isNotEmpty() && state.engineProbe.isNativeEngineLinked) {
                val msg = failingChecks.joinToString("; ") { "${it.title}: ${it.detail}" }
                recordVmError("Pre-flight Validation Failed", msg, "Resolve failing checks in Virtual Machine or Settings.")
                return@launch
            }

            appendLog(
                LogLevel.INFO,
                "QEMU",
                "Planned args: ${state.plannedQemuCommand.joinToString(" ")}"
            )

            val launchRequest = VmLaunchRequest(
                settings = state.settings,
                iso = state.isoResult,
                ovmfCodePath = "firmware/OVMF_CODE.fd",
                ovmfVarsPath = "firmware/OVMF_VARS.fd",
                diskImagePath = state.settings.virtualDiskPath,
                qemuArgs = state.plannedQemuCommand
            )

            when (val result = engineBridge.startVm(launchRequest)) {
                is EngineActionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            lastErrorTitle = null,
                            lastErrorDetail = null,
                            lastErrorRemediation = null
                        )
                    }
                    appendLog(LogLevel.INFO, "VM", result.message)
                }
                is EngineActionResult.Failure -> {
                    recordVmError(
                        title = "${result.code}: Startup Blocked",
                        detail = result.message,
                        remediation = result.remediation
                    )
                }
            }
        }
    }

    fun pauseVm() {
        viewModelScope.launch {
            when (val result = engineBridge.pauseVm()) {
                is EngineActionResult.Success -> appendLog(LogLevel.INFO, "VM", result.message)
                is EngineActionResult.Failure -> recordVmError(result.code, result.message, result.remediation)
            }
        }
    }

    fun resumeVm() {
        viewModelScope.launch {
            when (val result = engineBridge.resumeVm()) {
                is EngineActionResult.Success -> appendLog(LogLevel.INFO, "VM", result.message)
                is EngineActionResult.Failure -> recordVmError(result.code, result.message, result.remediation)
            }
        }
    }

    fun restartVm() {
        viewModelScope.launch {
            when (val result = engineBridge.restartVm()) {
                is EngineActionResult.Success -> appendLog(LogLevel.INFO, "VM", result.message)
                is EngineActionResult.Failure -> recordVmError(result.code, result.message, result.remediation)
            }
        }
    }

    fun shutdownVm(force: Boolean = false) {
        viewModelScope.launch {
            when (val result = engineBridge.shutdownVm(force)) {
                is EngineActionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            lastErrorTitle = null,
                            lastErrorDetail = null,
                            lastErrorRemediation = null
                        )
                    }
                    appendLog(LogLevel.INFO, "VM", result.message)
                }
                is EngineActionResult.Failure -> recordVmError(result.code, result.message, result.remediation)
            }
        }
    }

    fun toggleModifier(modifier: String) {
        _uiState.update { state ->
            val current = state.modifierStates
            val next = when (modifier) {
                "Ctrl" -> current.copy(ctrl = !current.ctrl)
                "Alt" -> current.copy(alt = !current.alt)
                "Shift" -> current.copy(shift = !current.shift)
                "Win" -> current.copy(win = !current.win)
                else -> current
            }
            state.copy(modifierStates = next)
        }
    }

    fun dispatchVirtualKey(keyLabel: String, linuxKeyCode: Int) {
        val state = _uiState.value
        val mods = state.modifierStates
        val combo = buildList {
            if (mods.ctrl) add("Ctrl")
            if (mods.alt) add("Alt")
            if (mods.shift) add("Shift")
            if (mods.win) add("Win")
            add(keyLabel)
        }.joinToString("+")

        val result = engineBridge.sendKeyEvent(
            GuestKeyEvent(
                keyLabel = keyLabel,
                linuxKeyCode = linuxKeyCode,
                ctrl = mods.ctrl,
                alt = mods.alt,
                shift = mods.shift,
                win = mods.win
            )
        )

        val status = when (result) {
            is EngineActionResult.Success -> "Sent $combo to guest HID keyboard."
            is EngineActionResult.Failure -> "Captured $combo (not sent: ${result.code})."
        }

        _uiState.update {
            it.copy(
                lastInputSummary = status,
                modifierStates = if (state.settings.stickyModifiers) ModifierStates() else state.modifierStates
            )
        }
        appendLog(
            if (result is EngineActionResult.Success) LogLevel.INFO else LogLevel.WARN,
            "Input",
            status
        )
    }

    fun sendCtrlAltDel() {
        val result = engineBridge.sendKeyEvent(
            GuestKeyEvent(
                keyLabel = "Del",
                linuxKeyCode = 111,
                ctrl = true,
                alt = true
            )
        )
        val status = when (result) {
            is EngineActionResult.Success -> "Sent Ctrl+Alt+Del to guest."
            is EngineActionResult.Failure -> "Ctrl+Alt+Del not dispatched: ${result.code} (display disconnected)."
        }
        _uiState.update { it.copy(lastInputSummary = status) }
        appendLog(
            if (result is EngineActionResult.Success) LogLevel.INFO else LogLevel.WARN,
            "Input",
            status
        )
    }

    fun dispatchPointer(normalizedX: Float, normalizedY: Float, action: PointerAction) {
        val state = _uiState.value
        val result = engineBridge.sendPointerEvent(
            GuestPointerEvent(
                normalizedX = normalizedX.coerceIn(0f, 1f),
                normalizedY = normalizedY.coerceIn(0f, 1f),
                mode = state.settings.touchInputMode,
                action = action
            )
        )
        val coord = String.format(Locale.US, "(%.2f, %.2f)", normalizedX, normalizedY)
        val msg = when (result) {
            is EngineActionResult.Success -> "Pointer $action at $coord sent."
            is EngineActionResult.Failure -> "Touch $action at $coord captured locally (display disconnected)."
        }
        _uiState.update { it.copy(lastInputSummary = msg) }
    }

    fun updateThemeMode(mode: ThemeMode) = persist { it.copy(themeMode = mode) }
    fun updateRamMb(ramMb: Int) = persist { it.copy(ramMb = ramMb.coerceIn(512, 8192)) }
    fun updateCpuCores(cores: Int) = persist { it.copy(cpuCores = cores.coerceIn(1, 16)) }
    fun updateDiskSizeGb(gb: Int) = persist { it.copy(virtualDiskSizeGb = gb.coerceIn(8, 256)) }
    fun updateResolution(res: DisplayResolution) = persist { it.copy(displayResolution = res) }
    fun updateScreenScaling(scaling: ScreenScalingMode) = persist { it.copy(screenScaling = scaling) }
    fun updateShowFunctionKeys(show: Boolean) = persist { it.copy(showFunctionKeys = show) }
    fun updateStickyModifiers(sticky: Boolean) = persist { it.copy(stickyModifiers = sticky) }
    fun updateKeyboardHaptics(enabled: Boolean) = persist { it.copy(keyboardHaptics = enabled) }
    fun updateTouchInputMode(mode: TouchInputMode) = persist { it.copy(touchInputMode = mode) }
    fun updateTapToClick(enabled: Boolean) = persist { it.copy(tapToClick = enabled) }
    fun updatePointerSensitivity(value: Float) = persist { it.copy(pointerSensitivity = value.coerceIn(0.4f, 2.5f)) }
    fun updateBootPriority(priority: BootPriority) = persist { it.copy(bootPriority = priority) }

    fun resetSettingsToDefaults() {
        viewModelScope.launch {
            settingsRepository.resetDefaultsPreservingDiskAndIso()
            appendLog(LogLevel.INFO, "Settings", "Settings reset to safe defaults (disk path and ISO preserved).")
        }
    }

    fun setLogFilter(level: LogLevel?) {
        _uiState.update { it.copy(logFilter = level) }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = emptyList()) }
        appendLog(LogLevel.INFO, "Diagnostics", "Diagnostic log cleared by user.")
    }

    fun buildSanitizedDiagnosticReport(): String {
        val s = _uiState.value
        val host = s.hostInfo
        return buildString {
            appendLine("=== WINDROID-11 DIAGNOSTIC REPORT ===")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Package: ${BuildConfig.APPLICATION_ID}")
            appendLine("Device: ${host.manufacturer} ${host.model} (${host.device})")
            appendLine("Android: ${host.androidRelease} (SDK ${host.sdkInt})")
            appendLine("ABIs: ${host.abis.joinToString()}")
            appendLine("Host CPU Cores: ${host.hostCpuCores}")
            appendLine("Host RAM: ${host.availRamMb} MB free / ${host.totalRamMb} MB total (lowMemory=${host.lowMemory})")
            appendLine(
                String.format(
                    Locale.US,
                    "Host Storage: %.2f GB free / %.2f GB total",
                    host.availStorageGb,
                    host.totalStorageGb
                )
            )
            appendLine()
            appendLine("--- Engine & VM State ---")
            appendLine("Engine Connection: ${s.connectionState.label}")
            appendLine("Power State: ${s.powerState.label}")
            appendLine("Last Error: ${s.lastErrorTitle ?: "None"} ${s.lastErrorDetail ?: ""}".trim())
            appendLine("Guest RAM: ${s.settings.ramMb} MB | vCPUs: ${s.settings.cpuCores} | Disk: ${s.settings.virtualDiskSizeGb} GB")
            appendLine("Display: ${s.settings.displayResolution.label} | Scaling: ${s.settings.screenScaling.name}")
            appendLine("Boot Priority: ${s.settings.bootPriority.name}")
            appendLine("ISO Selected: ${if (s.isoResult.isSelected) s.isoResult.displayName else "None"} (readable=${s.isoResult.isReadable}, iso9660=${s.isoResult.hasIso9660Magic}, elTorito=${s.isoResult.hasElToritoBootCatalog})")
            appendLine()
            appendLine("--- Planned QEMU Command ---")
            appendLine(s.plannedQemuCommand.joinToString(" "))
            appendLine()
            appendLine("--- Recent Logs (${s.logs.size}) ---")
            s.logs.takeLast(60).forEach { entry ->
                appendLine("[${entry.timestamp}] [${entry.level.badge}] [${entry.source}] ${entry.message}")
            }
        }
    }

    private fun persist(transform: (WindroidSettings) -> WindroidSettings) {
        viewModelScope.launch {
            try {
                settingsRepository.updateSettings(transform)
            } catch (e: Exception) {
                appendLog(LogLevel.ERROR, "Settings", "Failed to save settings: ${e.message}")
            }
        }
    }

    private fun recordVmError(title: String, detail: String, remediation: String) {
        _uiState.update {
            it.copy(
                powerState = VmPowerState.ERROR,
                lastErrorTitle = title,
                lastErrorDetail = detail,
                lastErrorRemediation = remediation
            )
        }
        appendLog(LogLevel.ERROR, "VM", "$title — $detail ($remediation)")
    }

    private fun appendLog(level: LogLevel, source: String, message: String) {
        val entry = DiagnosticLogEntry(
            id = logIdGen.getAndIncrement(),
            timestamp = timeFormat.format(Date()),
            level = level,
            source = source,
            message = message
        )
        _uiState.update { state ->
            state.copy(logs = (state.logs + entry).takeLast(250))
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WindroidViewModel(application) as T
        }
    }
}
