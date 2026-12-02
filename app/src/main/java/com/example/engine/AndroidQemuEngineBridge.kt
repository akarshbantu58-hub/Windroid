package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.compose.ui.graphics.ImageBitmap
import com.example.domain.model.BootPriority
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.LogLevel
import com.example.domain.model.VmPowerState
import com.example.domain.model.WindroidSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

/**
 * Real Android QEMU Process + QMP + VNC Engine Bridge.
 *
 * Detects ARM64 `libqemu-system-x86_64.so` in `nativeLibraryDir` and UEFI OVMF firmware
 * in `assets/firmware/` or `filesDir/firmware/`. Stages SAF ISOs safely, provisions
 * persistent QCOW2 virtual disks, launches QEMU via ProcessBuilder, and streams VNC + QMP.
 * If required native binaries or firmware are absent, honestly reports exact missing files.
 */
class AndroidQemuEngineBridge(private val context: Context) : VmEngineBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locator = QemuRuntimeLocator(context)
    private val qmpClient = QmpControlClient()
    private val vncClient = VncSessionClient()

    private val _telemetry = MutableStateFlow(VmEngineTelemetry())
    override val telemetry: StateFlow<VmEngineTelemetry> = _telemetry.asStateFlow()

    override val framebuffer: StateFlow<ImageBitmap?> = vncClient.framebuffer

    private val _engineLogs = MutableSharedFlow<Pair<LogLevel, String>>(extraBufferCapacity = 64)
    override val engineLogs: Flow<Pair<LogLevel, String>> = _engineLogs.asSharedFlow()

    private var qemuProcess: Process? = null
    private var monitorJob: Job? = null
    private var nbdIsoServer: NbdIsoServer? = null

    init {
        scope.launch {
            vncClient.connected.collect { connected ->
                _telemetry.value = _telemetry.value.copy(framebufferConnected = connected)
            }
        }
        refreshProbeState()
    }

    private fun refreshProbeState(): EngineProbeResult {
        val probe = probeEngineAvailability()
        _telemetry.value = _telemetry.value.copy(
            connectionState = if (probe.isNativeEngineLinked) {
                if (qemuProcess != null) EngineConnectionState.ACTIVE else EngineConnectionState.READY
            } else {
                EngineConnectionState.DISCONNECTED
            },
            engineVersion = if (probe.isNativeEngineLinked) {
                "QEMU x86_64 Linked (${File(probe.qemuBinaryPath.orEmpty()).name})"
            } else {
                "Native QEMU Binary Not Linked"
            }
        )
        return probe
    }

    override fun probeEngineAvailability(): EngineProbeResult {
        val qemuBin = locator.findQemuBinary()
        val hasCode = locator.hasOvmfCodeAssetOrFile()
        val hasVars = locator.hasOvmfVarsAssetOrFile()

        val missing = buildList {
            if (qemuBin == null) {
                add("libqemu-system-x86_64.so (place ARM64 ELF binary + deps in app/src/main/jniLibs/arm64-v8a/)")
            }
            if (!hasCode) {
                add("OVMF_CODE.fd / OVMF_CODE_4M.fd (place in app/src/main/assets/firmware/)")
            }
            if (!hasVars) {
                add("OVMF_VARS.fd / OVMF_VARS_4M.fd (place in app/src/main/assets/firmware/)")
            }
        }

        val linked = missing.isEmpty()
        val summary = if (linked) {
            "QEMU binary and OVMF UEFI firmware detected and ready."
        } else {
            "Missing native runtime files: ${missing.joinToString("; ")}"
        }

        return EngineProbeResult(
            isNativeEngineLinked = linked,
            missingComponents = missing,
            summary = summary,
            qemuBinaryPath = qemuBin?.absolutePath,
            ovmfCodeReady = hasCode,
            ovmfVarsReady = hasVars
        )
    }

    override fun buildPlannedQemuCommand(
        settings: WindroidSettings,
        iso: IsoInspectionResult
    ): List<String> = buildQemuCommandInternal(settings, iso, isoSourceOverride = null)

    private fun buildQemuCommandInternal(
        settings: WindroidSettings,
        iso: IsoInspectionResult,
        isoSourceOverride: String?
    ): List<String> {
        val qemuExe = locator.findQemuBinary()?.absolutePath ?: "qemu-system-x86_64"
        val fwDir = File(context.filesDir, "firmware")
        val codePath = File(fwDir, "OVMF_CODE_4M.fd").takeIf { it.exists() }?.absolutePath
            ?: File(fwDir, "OVMF_CODE.fd").absolutePath
        val varsPath = File(fwDir, "OVMF_VARS.fd").absolutePath
        val diskPath = File(context.filesDir, settings.virtualDiskPath).absolutePath

        val isoBootIndex = if (settings.bootPriority == BootPriority.ISO_FIRST) 0 else 1
        val diskBootIndex = if (settings.bootPriority == BootPriority.ISO_FIRST) 1 else 0
        val stagedIso = stagedIsoFileFor(iso)
        val isoSource = when {
            !isoSourceOverride.isNullOrBlank() -> isoSourceOverride
            stagedIso != null && stagedIso.exists() -> stagedIso.absolutePath
            iso.isSelected -> iso.uriString
            else -> "<NO_ISO_SELECTED>"
        }

        return buildList {
            add(qemuExe)
            if (fwDir.exists()) {
                addAll(listOf("-L", fwDir.absolutePath))
            }
            addAll(listOf("-machine", "q35,accel=tcg"))
            addAll(listOf("-cpu", "qemu64,+ssse3,+sse4.1,+sse4.2,+popcnt,+cx16,+lahf_lm"))
            addAll(listOf("-smp", "cores=${settings.cpuCores}"))
            addAll(listOf("-m", "${settings.ramMb}M"))
            addAll(listOf("-rtc", "base=localtime"))
            addAll(listOf("-drive", "if=pflash,format=raw,readonly=on,file=$codePath"))
            addAll(listOf("-drive", "if=pflash,format=raw,file=$varsPath"))
            addAll(listOf("-device", "ich9-ahci,id=ahci"))
            addAll(listOf("-drive", "id=hd0,if=none,format=qcow2,file=$diskPath"))
            addAll(listOf("-device", "ide-hd,drive=hd0,bus=ahci.0,bootindex=$diskBootIndex"))
            if (iso.isSelected) {
                addAll(listOf("-drive", "id=cd0,if=none,media=cdrom,readonly=on,file=$isoSource"))
                addAll(listOf("-device", "ide-cd,drive=cd0,bus=ahci.1,bootindex=$isoBootIndex"))
            }
            if (!File(fwDir, "efi-e1000e.rom").exists()) {
                addAll(listOf("-nic", "none"))
            }
            addAll(listOf("-device", "ramfb"))
            addAll(listOf("-device", "qemu-xhci"))
            addAll(listOf("-device", "usb-kbd"))
            addAll(listOf("-device", "usb-tablet"))
            addAll(listOf("-display", "vnc=127.0.0.1:0"))
            addAll(listOf("-qmp", "tcp:127.0.0.1:4444,server=on,wait=off"))
        }
    }

    override suspend fun startVm(config: VmLaunchRequest): EngineActionResult = withContext(Dispatchers.IO) {
        if (qemuProcess != null) {
            return@withContext EngineActionResult.Failure(
                code = "ERR_ALREADY_RUNNING",
                message = "A QEMU VM process is already active.",
                remediation = "Shut down the current VM before starting another instance."
            )
        }

        val probe = refreshProbeState()
        if (!probe.isNativeEngineLinked) {
            val detail = probe.summary
            _telemetry.value = _telemetry.value.copy(
                connectionState = EngineConnectionState.DISCONNECTED,
                powerState = VmPowerState.ERROR,
                lastErrorCode = "ERR_NATIVE_ENGINE_MISSING",
                lastErrorDetail = detail
            )
            return@withContext EngineActionResult.Failure(
                code = "ERR_NATIVE_ENGINE_MISSING",
                message = detail,
                remediation = "Add ARM64 libqemu-system-x86_64.so (+ shared libraries) under app/src/main/jniLibs/arm64-v8a/ and OVMF firmware under app/src/main/assets/firmware/."
            )
        }

        _telemetry.value = _telemetry.value.copy(
            powerState = VmPowerState.STARTING,
            lastErrorCode = null,
            lastErrorDetail = null
        )

        // 1. Prepare UEFI OVMF CODE & persistent OVMF_VARS
        val firmware = locator.prepareFirmwareFiles()
        if (firmware == null) {
            return@withContext failStart(
                "ERR_FIRMWARE_MISSING",
                "Failed to extract OVMF_CODE.fd and OVMF_VARS.fd into ${context.filesDir}/firmware.",
                "Verify assets/firmware/ contains valid EDK2 OVMF files."
            )
        }
        emitLog(LogLevel.INFO, "UEFI firmware ready: ${firmware.ovmfCode.name} + ${firmware.ovmfVars.name}")

        // 2. Provision or preserve persistent QCOW2 disk
        val diskFile = File(context.filesDir, config.settings.virtualDiskPath)
        val diskRes = Qcow2DiskProvisioner.ensureDiskReady(
            diskFile = diskFile,
            virtualSizeGb = config.settings.virtualDiskSizeGb,
            qemuImgBinary = locator.findQemuImgBinary()
        )
        when (diskRes) {
            is Qcow2DiskProvisioner.DiskResult.Ready -> emitLog(LogLevel.INFO, diskRes.detail)
            is Qcow2DiskProvisioner.DiskResult.Error -> {
                return@withContext failStart("ERR_DISK_SETUP", diskRes.message, "Free storage or inspect existing disk file.")
            }
        }

        // 3. Expose SAF ISO via zero-copy loopback NBD server when seekable, else stage locally
        var isoDriveSource: String? = null
        if (config.iso.isSelected) {
            val nbd = startNbdServerForIso(config.iso)
            if (nbd != null) {
                nbdIsoServer = nbd
                isoDriveSource = nbd.nbdUri
                emitLog(LogLevel.INFO, "Zero-copy NBD ISO bridge active at ${nbd.nbdUri} (${config.iso.displayName}).")
            } else {
                val stageRes = stageIsoIfNeeded(config.iso)
                if (stageRes.isFailure) {
                    val msg = stageRes.exceptionOrNull()?.message ?: "Failed to stage ISO."
                    return@withContext failStart(
                        "ERR_ISO_STAGING",
                        msg,
                        "Free internal storage so the selected ISO can be staged for seekable QEMU access."
                    )
                }
                isoDriveSource = stageRes.getOrThrow().absolutePath
            }
        }

        // 4. Build final real launch command and start QEMU process
        val finalArgs = buildQemuCommandInternal(config.settings, config.iso, isoDriveSource)
        emitLog(LogLevel.INFO, "Launching QEMU: ${finalArgs.joinToString(" ")}")

        return@withContext try {
            val pb = ProcessBuilder(finalArgs).apply {
                directory(context.filesDir)
                redirectErrorStream(true)
                environment()["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir.orEmpty()
                environment()["TMPDIR"] = context.cacheDir.absolutePath
                environment()["HOME"] = context.filesDir.absolutePath
                environment()["QEMU_AUDIO_DRV"] = "none"
            }
            val process = pb.start()
            qemuProcess = process

            _telemetry.value = _telemetry.value.copy(
                connectionState = EngineConnectionState.ACTIVE,
                powerState = VmPowerState.RUNNING,
                guestResolution = config.settings.displayResolution
            )

            monitorJob = scope.launch {
                try {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            emitLog(LogLevel.INFO, "QEMU: $line")
                        }
                    }
                } catch (_: Exception) {
                }
                val exitCode = process.waitFor()
                qemuProcess = null
                nbdIsoServer?.close()
                nbdIsoServer = null
                vncClient.disconnect()
                val crashed = exitCode != 0
                emitLog(
                    if (crashed) LogLevel.ERROR else LogLevel.INFO,
                    "QEMU process exited with code $exitCode."
                )
                _telemetry.value = _telemetry.value.copy(
                    connectionState = EngineConnectionState.READY,
                    powerState = if (crashed) VmPowerState.ERROR else VmPowerState.STOPPED,
                    framebufferConnected = false,
                    lastErrorCode = if (crashed) "ERR_QEMU_EXIT_$exitCode" else null,
                    lastErrorDetail = if (crashed) "QEMU terminated unexpectedly with exit code $exitCode." else null
                )
            }

            vncClient.connect(scope) { msg ->
                emitLog(LogLevel.INFO, msg)
            }

            EngineActionResult.Success("QEMU process started; connecting VNC display on 127.0.0.1:5900.")
        } catch (e: Exception) {
            qemuProcess = null
            nbdIsoServer?.close()
            nbdIsoServer = null
            failStart(
                "ERR_QEMU_EXEC",
                "Failed to execute QEMU: ${e.message ?: e.javaClass.simpleName}",
                "Verify ARM64 ELF dependencies and jniLibs packaging."
            )
        }
    }

    override suspend fun pauseVm(): EngineActionResult {
        if (qemuProcess == null) return notRunning("pause")
        val res = qmpClient.executeCommand("stop")
        return if (res.isSuccess) {
            _telemetry.value = _telemetry.value.copy(powerState = VmPowerState.PAUSED)
            EngineActionResult.Success("VM paused via QMP.")
        } else {
            EngineActionResult.Failure("ERR_QMP_STOP", res.exceptionOrNull()?.message ?: "QMP stop failed", "Check QMP socket.")
        }
    }

    override suspend fun resumeVm(): EngineActionResult {
        if (qemuProcess == null) return notRunning("resume")
        val res = qmpClient.executeCommand("cont")
        return if (res.isSuccess) {
            _telemetry.value = _telemetry.value.copy(powerState = VmPowerState.RUNNING)
            EngineActionResult.Success("VM resumed via QMP.")
        } else {
            EngineActionResult.Failure("ERR_QMP_CONT", res.exceptionOrNull()?.message ?: "QMP cont failed", "Check QMP socket.")
        }
    }

    override suspend fun restartVm(): EngineActionResult {
        if (qemuProcess == null) return notRunning("restart")
        val res = qmpClient.executeCommand("system_reset")
        return if (res.isSuccess) {
            EngineActionResult.Success("Sent system_reset via QMP.")
        } else {
            EngineActionResult.Failure("ERR_QMP_RESET", res.exceptionOrNull()?.message ?: "QMP reset failed", "Check QMP socket.")
        }
    }

    override suspend fun shutdownVm(force: Boolean): EngineActionResult = withContext(Dispatchers.IO) {
        val proc = qemuProcess
        if (proc == null) {
            vncClient.disconnect()
            _telemetry.value = _telemetry.value.copy(
                powerState = VmPowerState.STOPPED,
                framebufferConnected = false
            )
            return@withContext EngineActionResult.Success("VM state reset to Stopped.")
        }

        if (!force) {
            qmpClient.executeCommand("system_powerdown")
        } else {
            qmpClient.executeCommand("quit")
            proc.destroy()
        }
        vncClient.disconnect()
        monitorJob?.cancel()
        qemuProcess = null
        nbdIsoServer?.close()
        nbdIsoServer = null
        _telemetry.value = _telemetry.value.copy(
            connectionState = EngineConnectionState.READY,
            powerState = VmPowerState.STOPPED,
            framebufferConnected = false
        )
        EngineActionResult.Success("VM shutdown completed.")
    }

    override fun sendKeyEvent(event: GuestKeyEvent): EngineActionResult {
        return if (vncClient.sendKeyEvent(event)) {
            EngineActionResult.Success("Sent ${event.keyLabel}")
        } else {
            EngineActionResult.Failure(
                code = "ERR_DISPLAY_DISCONNECTED",
                message = "Key '${event.keyLabel}' not sent — guest VNC display is disconnected.",
                remediation = "Start QEMU and wait for VNC framebuffer connection."
            )
        }
    }

    override fun sendPointerEvent(event: GuestPointerEvent): EngineActionResult {
        return if (vncClient.sendPointerEvent(event)) {
            EngineActionResult.Success("Sent pointer ${event.action}")
        } else {
            EngineActionResult.Failure(
                code = "ERR_DISPLAY_DISCONNECTED",
                message = "Pointer event (${event.action}) not sent — guest VNC display is disconnected.",
                remediation = "Start QEMU and wait for VNC framebuffer connection."
            )
        }
    }

    private fun startNbdServerForIso(iso: IsoInspectionResult): NbdIsoServer? {
        return try {
            val uri = Uri.parse(iso.uriString)
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val size = runCatching { channel.size() }.getOrDefault(-1L)
                .takeIf { it > 0L }
                ?: iso.sizeBytes
            if (size <= 0L) {
                runCatching { channel.close() }
                runCatching { pfd.close() }
                return null
            }
            NbdIsoServer(channel = channel, exportSize = size, extraClosable = pfd) { msg ->
                emitLog(LogLevel.INFO, msg)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun stagedIsoFileFor(iso: IsoInspectionResult): File? {
        if (!iso.isSelected) return null
        val safeName = iso.displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "installer.iso" }
        return File(File(context.filesDir, "isos"), safeName)
    }

    private fun stageIsoIfNeeded(iso: IsoInspectionResult): Result<File> = runCatching {
        val isoDir = File(context.filesDir, "isos")
        if (!isoDir.exists() && !isoDir.mkdirs()) {
            error("Unable to create ISO staging folder.")
        }
        val target = stagedIsoFileFor(iso) ?: error("Invalid ISO metadata.")
        if (target.exists() && iso.sizeBytes > 0L && target.length() == iso.sizeBytes) {
            emitLog(LogLevel.INFO, "Reusing already-staged ISO: ${target.name} (${target.length()} bytes).")
            return@runCatching target
        }

        val freeBytes = StatFs(context.filesDir.absolutePath).availableBytes
        val neededBytes = iso.sizeBytes + 512L * 1024L * 1024L
        if (iso.sizeBytes > 0L && freeBytes < neededBytes) {
            error(
                "Insufficient internal storage to stage ${iso.displayName} (${iso.sizeBytes / (1024 * 1024)} MB needed + 512 MB buffer, ${freeBytes / (1024 * 1024)} MB free)."
            )
        }

        val uri = Uri.parse(iso.uriString)
        emitLog(LogLevel.INFO, "Staging ISO ${iso.displayName} into app storage for seekable QEMU access...")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output, bufferSize = 256 * 1024)
            }
        } ?: error("Cannot open input stream for selected ISO.")

        emitLog(LogLevel.INFO, "Staged ISO ready (${target.length()} bytes).")
        target
    }

    private fun failStart(code: String, message: String, remediation: String): EngineActionResult.Failure {
        _telemetry.value = _telemetry.value.copy(
            powerState = VmPowerState.ERROR,
            lastErrorCode = code,
            lastErrorDetail = message
        )
        return EngineActionResult.Failure(code, message, remediation)
    }

    private fun notRunning(action: String): EngineActionResult.Failure {
        return EngineActionResult.Failure(
            code = "ERR_VM_NOT_RUNNING",
            message = "Cannot $action VM: QEMU process is not active.",
            remediation = "Start the VM first."
        )
    }

    private fun emitLog(level: LogLevel, message: String) {
        _engineLogs.tryEmit(level to message)
    }
}
