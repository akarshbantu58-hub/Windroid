package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.HostSystemInspector
import com.example.domain.model.BootPriority
import com.example.domain.model.CheckStatus
import com.example.domain.model.EngineConnectionState
import com.example.domain.model.HostSystemInfo
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.VmPowerState
import com.example.domain.model.WindroidSettings
import com.example.engine.DisconnectedNativeEngineBridge
import com.example.engine.EngineActionResult
import com.example.engine.VmLaunchRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Windroid 11`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Windroid 11", appName)
    }

    @Test
    fun `disconnected engine bridge never fakes running state`() = runTest {
        val bridge = DisconnectedNativeEngineBridge()
        val probe = bridge.probeEngineAvailability()
        assertFalse(probe.isNativeEngineLinked)

        val settings = WindroidSettings()
        val iso = IsoInspectionResult(uriString = "content://docs/win11.iso", displayName = "win11.iso", isReadable = true)
        val args = bridge.buildPlannedQemuCommand(settings, iso)
        assertTrue(args.contains("q35,accel=tcg"))
        assertTrue(args.any { it.contains("ide-cd,drive=cd0,bus=ahci.1,bootindex=0") })

        val result = bridge.startVm(
            VmLaunchRequest(
                settings = settings,
                iso = iso,
                ovmfCodePath = "OVMF_CODE.fd",
                ovmfVarsPath = "OVMF_VARS.fd",
                diskImagePath = settings.virtualDiskPath,
                qemuArgs = args
            )
        )
        assertTrue(result is EngineActionResult.Failure)
        assertEquals(EngineConnectionState.DISCONNECTED, bridge.telemetry.value.connectionState)
        assertEquals(VmPowerState.ERROR, bridge.telemetry.value.powerState)
        assertFalse(bridge.telemetry.value.framebufferConnected)
    }

    @Test
    fun `ram and storage validation flags constrained tablet limits`() {
        val constrainedHost = HostSystemInfo(
            manufacturer = "Samsung",
            model = "SM-X110",
            device = "gta9wifi",
            androidRelease = "16",
            sdkInt = 36,
            abis = listOf("arm64-v8a"),
            hostCpuCores = 8,
            totalRamMb = 3990,
            availRamMb = 1126,
            lowMemory = false,
            totalStorageBytes = 55_600_000_000L,
            availStorageBytes = 2_040_000_000L
        )
        val unsafeSettings = WindroidSettings(ramMb = 2048, cpuCores = 2, virtualDiskSizeGb = 64)
        val feedback = HostSystemInspector.validateSettings(unsafeSettings, constrainedHost)
        assertNotNull(feedback.ramWarning)
        assertNotNull(feedback.diskWarning)

        val checks = HostSystemInspector.buildPreflightChecks(
            settings = unsafeSettings,
            host = constrainedHost,
            iso = IsoInspectionResult(),
            engineProbe = DisconnectedNativeEngineBridge().probeEngineAvailability()
        )
        assertTrue(checks.any { it.title == "Native QEMU Engine" && it.status == CheckStatus.FAIL })
        assertTrue(checks.any { it.title == "Guest RAM Headroom" && it.status == CheckStatus.FAIL })
        assertTrue(checks.any { it.title == "Internal Storage Headroom" && it.status == CheckStatus.FAIL })
    }

    @Test
    fun `boot priority switches cdrom bootindex between 0 and 1`() {
        val bridge = DisconnectedNativeEngineBridge()
        val iso = IsoInspectionResult(uriString = "content://docs/win11.iso", displayName = "win11.iso")

        val isoFirstArgs = bridge.buildPlannedQemuCommand(
            WindroidSettings(bootPriority = BootPriority.ISO_FIRST),
            iso
        )
        assertTrue(isoFirstArgs.any { it == "ide-cd,drive=cd0,bus=ahci.1,bootindex=0" })
        assertTrue(isoFirstArgs.any { it == "ide-hd,drive=hd0,bus=ahci.0,bootindex=1" })

        val diskFirstArgs = bridge.buildPlannedQemuCommand(
            WindroidSettings(bootPriority = BootPriority.DISK_FIRST),
            iso
        )
        assertTrue(diskFirstArgs.any { it == "ide-cd,drive=cd0,bus=ahci.1,bootindex=1" })
        assertTrue(diskFirstArgs.any { it == "ide-hd,drive=hd0,bus=ahci.0,bootindex=0" })
    }
}
