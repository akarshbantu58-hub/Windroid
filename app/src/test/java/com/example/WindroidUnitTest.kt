package com.example

import com.example.data.FolderScanResult
import com.example.data.HostSystemInspector
import com.example.data.remote.AppUpdate
import com.example.data.remote.DownloadAuditEntry
import com.example.data.remote.OnlineUpdatesRepository
import com.example.data.remote.UserSyncState
import com.example.domain.model.BootPriority
import com.example.domain.model.CheckStatus
import com.example.domain.model.DiscoveredIsoItem
import com.example.domain.model.HostSystemInfo
import com.example.domain.model.IsoInspectionResult
import com.example.domain.model.WindroidSettings
import com.example.engine.DisconnectedNativeEngineBridge
import com.example.engine.FirmwareDownloadManager
import com.example.engine.NbdIsoServer
import com.example.engine.Qcow2DiskProvisioner
import com.example.engine.VncSessionClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.RandomAccessFile
import java.net.Socket
import java.nio.file.Files

class WindroidUnitTest {

    @Test
    fun `qcow2 disk provisioner creates valid sparse image and preserves existing disk`() {
        val tempDir = Files.createTempDirectory("windroid_qcow2_test").toFile()
        val diskFile = tempDir.resolve("windows11_x64.qcow2")
        try {
            val created = Qcow2DiskProvisioner.ensureDiskReady(diskFile, 32, null)
            assertTrue(created is Qcow2DiskProvisioner.DiskResult.Ready)
            assertTrue((created as Qcow2DiskProvisioner.DiskResult.Ready).createdNew)
            assertTrue(Qcow2DiskProvisioner.hasValidQcow2Header(diskFile))

            val preserved = Qcow2DiskProvisioner.ensureDiskReady(diskFile, 32, null)
            assertTrue(preserved is Qcow2DiskProvisioner.DiskResult.Ready)
            assertFalse((preserved as Qcow2DiskProvisioner.DiskResult.Ready).createdNew)
        } finally {
            diskFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun `vnc client maps special uefi and windows keys to x11 keysyms`() {
        assertEquals(0xFF1B, VncSessionClient.linuxKeyToX11Keysym("Esc", 1))
        assertEquals(0xFF0D, VncSessionClient.linuxKeyToX11Keysym("Enter", 28))
        assertEquals(0xFFBE, VncSessionClient.linuxKeyToX11Keysym("F1", 59))
        assertEquals(0xFFFF, VncSessionClient.linuxKeyToX11Keysym("Del", 111))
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
            totalRamMb = 3765,
            availRamMb = 777,
            lowMemory = false,
            totalStorageBytes = 51_776_000_000L,
            availStorageBytes = 7_183_000_000L
        )
        val unsafeSettings = WindroidSettings(ramMb = 1024, cpuCores = 2, virtualDiskSizeGb = 32)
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
    }

    @Test
    fun `boot priority switches cdrom bootindex between 0 and 1`() {
        val bridge = DisconnectedNativeEngineBridge()
        val iso = IsoInspectionResult(uriString = "content://docs/win11.iso", displayName = "win11.iso")

        val isoFirstArgs = bridge.buildPlannedQemuCommand(
            WindroidSettings(bootPriority = BootPriority.ISO_FIRST),
            iso
        )
        assertTrue(isoFirstArgs.any { it.contains("+popcnt") && it.contains("+cx16") && it.contains("+lahf_lm") })
        assertTrue(isoFirstArgs.contains("base=localtime"))
        assertTrue(isoFirstArgs.any { it == "ide-cd,drive=cd0,bus=ahci.1,bootindex=0" })
        assertTrue(isoFirstArgs.any { it == "ide-hd,drive=hd0,bus=ahci.0,bootindex=1" })

        val diskFirstArgs = bridge.buildPlannedQemuCommand(
            WindroidSettings(bootPriority = BootPriority.DISK_FIRST),
            iso
        )
        assertTrue(diskFirstArgs.any { it == "ide-cd,drive=cd0,bus=ahci.1,bootindex=1" })
        assertTrue(diskFirstArgs.any { it == "ide-hd,drive=hd0,bus=ahci.0,bootindex=0" })
    }

    @Test
    fun `notification and auto-scan settings have safe defaults and discovered iso model preserves fields`() {
        val defaults = WindroidSettings()
        assertTrue(defaults.notificationsEnabled)
        assertTrue(defaults.autoScanIsoOnStartup)
        assertEquals("", defaults.isoFolderUri)
        assertEquals("", defaults.isoFolderLabel)

        val item = DiscoveredIsoItem(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/win11.iso",
            displayName = "Windows11_x64.iso",
            sizeBytes = 3_221_225_472L,
            folderLabel = "Download"
        )
        val scan = FolderScanResult(
            folderUriString = "content://tree/primary%3ADownload",
            folderLabel = "Download",
            hasPermission = true,
            items = listOf(item)
        )
        assertTrue(scan.hasPermission)
        assertEquals(1, scan.items.size)
        assertEquals("Windows11_x64.iso", scan.items.first().displayName)
    }

    @Test
    fun `nbd iso server negotiates NBD_OPT_GO serves random reads and rejects writes`() {
        val tempFile = Files.createTempFile("windroid_nbd_test", ".iso").toFile()
        val payload = ByteArray(8192) { idx -> (idx * 31 and 0xFF).toByte() }
        tempFile.writeBytes(payload)

        val raf = RandomAccessFile(tempFile, "r")
        val server = NbdIsoServer(raf.channel, tempFile.length(), raf)
        try {
            Socket("127.0.0.1", server.port).use { sock ->
                val input = DataInputStream(sock.getInputStream())
                val output = DataOutputStream(sock.getOutputStream())

                // Server greeting
                assertEquals(0x4e42444d41474943L, input.readLong()) // NBDMAGIC
                assertEquals(0x49484156454f5054L, input.readLong()) // IHAVEOPT
                assertEquals(0x0003, input.readUnsignedShort())

                // Client flags: NBD_FLAG_C_FIXED_NEWSTYLE | NBD_FLAG_C_NO_ZEROES
                output.writeInt(0x0003)

                // Option: NBD_OPT_GO (7) with empty export
                output.writeLong(0x49484156454f5054L)
                output.writeInt(7)
                output.writeInt(6)
                output.writeInt(0) // export name length = 0
                output.writeShort(0) // 0 info requests
                output.flush()

                // Read NBD_REP_INFO (export size), NBD_REP_INFO (block sizes), then NBD_REP_ACK
                var acked = false
                var reportedSize = -1L
                while (!acked) {
                    assertEquals(0x0003e889045565a9L, input.readLong())
                    assertEquals(7, input.readInt())
                    val repType = input.readInt()
                    val len = input.readInt()
                    val repBytes = ByteArray(len)
                    if (len > 0) input.readFully(repBytes)
                    if (repType == 3 && len == 12) {
                        val bb = java.nio.ByteBuffer.wrap(repBytes)
                        assertEquals(0, bb.short.toInt())
                        reportedSize = bb.long
                    } else if (repType == 1) {
                        acked = true
                    }
                }
                assertEquals(8192L, reportedSize)

                // Read 1024 bytes from offset 3072
                output.writeInt(0x25609513)
                output.writeShort(0)
                output.writeShort(0) // NBD_CMD_READ
                output.writeLong(42L)
                output.writeLong(3072L)
                output.writeInt(1024)
                output.flush()

                assertEquals(0x67446698, input.readInt())
                assertEquals(0, input.readInt())
                assertEquals(42L, input.readLong())
                val readBack = ByteArray(1024)
                input.readFully(readBack)
                assertArrayEquals(payload.copyOfRange(3072, 4096), readBack)

                // Attempt NBD_CMD_WRITE -> expect EPERM (1)
                output.writeInt(0x25609513)
                output.writeShort(0)
                output.writeShort(1) // NBD_CMD_WRITE
                output.writeLong(99L)
                output.writeLong(0L)
                output.writeInt(4)
                output.write(byteArrayOf(1, 2, 3, 4))
                output.flush()

                assertEquals(0x67446698, input.readInt())
                assertEquals(1, input.readInt()) // EPERM
                assertEquals(99L, input.readLong())

                // Disconnect
                output.writeInt(0x25609513)
                output.writeShort(0)
                output.writeShort(2) // NBD_CMD_DISC
                output.writeLong(100L)
                output.writeLong(0L)
                output.writeInt(0)
                output.flush()
            }
        } finally {
            server.close()
            tempFile.delete()
        }
    }

    @Test
    fun `firmware validator accepts FVH volume header and rejects invalid files`() {
        val validFw = Files.createTempFile("ovmf_valid", ".fd").toFile()
        val invalidFw = Files.createTempFile("ovmf_invalid", ".fd").toFile()
        try {
            val validBytes = ByteArray(256 * 1024)
            "_FVH".toByteArray().copyInto(validBytes, destinationOffset = 0x28)
            validFw.writeBytes(validBytes)
            assertTrue(FirmwareDownloadManager.isValidUefiImage(validFw))

            invalidFw.writeBytes(ByteArray(256 * 1024))
            assertFalse(FirmwareDownloadManager.isValidUefiImage(invalidFw))
        } finally {
            validFw.delete()
            invalidFw.delete()
        }
    }

    @Test
    fun `firestore online update models support no-arg defaults and repository allowlists`() {
        val defaultUpdate = AppUpdate()
        assertTrue(defaultUpdate.active)
        assertEquals("stable", defaultUpdate.channel)
        assertEquals("", defaultUpdate.id)

        val defaultSync = UserSyncState()
        assertFalse(defaultSync.firmwareCached)
        assertFalse(defaultSync.qemuLinked)

        val defaultLog = DownloadAuditEntry()
        assertEquals("downloading", defaultLog.status)
        assertEquals("firmware", defaultLog.artifactType)

        assertTrue(OnlineUpdatesRepository.ALLOWED_CHANNELS.containsAll(listOf("stable", "beta", "qemu-runtime")))
        assertTrue(OnlineUpdatesRepository.ALLOWED_DOWNLOAD_STATUSES.contains("cached"))
        assertEquals("akarshbantu58@gmail.com", OnlineUpdatesRepository.ADMIN_EMAIL)

        val progress = FirmwareDownloadManager.DownloadProgress(
            stage = "Downloading OVMF",
            downloadedBytes = 1024L,
            totalBytes = 2048L,
            fraction = 0.5f,
            bytesPerSec = 512L
        )
        assertEquals(0.5f, progress.fraction)
    }
}
