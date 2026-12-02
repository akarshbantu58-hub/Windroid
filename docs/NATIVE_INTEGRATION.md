# Native Android QEMU / QubeVM Integration Contract

This document defines the exact contract required to connect the **WINDROID-11** companion UI (`com.example`) to a native Android `qemu-system-x86_64` (TCG on ARM64) engine.

## 1. Kotlin Bridge Interface (`com.example.engine.VmEngineBridge`)

Replace `DisconnectedNativeEngineBridge` in `WindroidViewModel` with your native implementation of `VmEngineBridge`:

- `telemetry: StateFlow<VmEngineTelemetry>`: Emit real power state (`STOPPED`, `STARTING`, `RUNNING`, `PAUSED`, `ERROR`), `EngineConnectionState`, `framebufferConnected`, and native error details.
- `probeEngineAvailability(): EngineProbeResult`: Return `isNativeEngineLinked = true` only after verifying `System.loadLibrary(...)`, QEMU binary/assets, and `OVMF_CODE.fd` / `OVMF_VARS.fd` presence.
- `startVm(config: VmLaunchRequest): EngineActionResult`: Launch QEMU using the validated `VmLaunchRequest`, preserving existing `qcow2` disks and per-VM `OVMF_VARS.fd` NVRAM files.
- `pauseVm()`, `resumeVm()`, `restartVm()`, `shutdownVm(force: Boolean)`: Forward QMP (`stop`, `cont`, `system_reset`, `system_powerdown`/`quit`) commands to QEMU.
- `sendKeyEvent(event: GuestKeyEvent)` & `sendPointerEvent(event: GuestPointerEvent)`: Forward Linux keycodes/modifiers and normalized pointer coordinates to QEMU's `usb-kbd` / `usb-tablet` via VNC/SPICE or JNI input pipe.

## 2. Critical QEMU Boot & Android SAF Requirements

1. **SAF ISO Access (`content://` URIs)**:
   - The UI persists read access via `takePersistableUriPermission`.
   - Native QEMU cannot open `content://` directly; open a `ParcelFileDescriptor` (`"r"`) in Kotlin via `contentResolver.openFileDescriptor(uri, "r")` and pass `/proc/self/fd/<fd>` (with `detachFd()` or keeping the PFD open for the VM lifetime) or copy the verified ISO into app-private storage if host free space permits.
2. **UEFI Firmware (`OVMF_CODE.fd` + `OVMF_VARS.fd`)**:
   - Attach `OVMF_CODE.fd` read-only via `pflash` unit 0.
   - Copy a clean `OVMF_VARS.fd` into app files per VM and attach it read-write via `pflash` unit 1 so UEFI boot variables persist without corrupting the template.
3. **Optical DVD & Hard Disk Attachment (`q35` + `ich9-ahci`)**:
   - Attach the hard disk on `ahci.0` (`ide-hd`) and the Windows `.iso` on `ahci.1` (`ide-cd`) with explicit `bootindex=0` on the installer DVD when `BootPriority.ISO_FIRST` is active.
   - Do not attach the installer ISO as `if=virtio`; OVMF relies on `media=cdrom` on AHCI/SCSI to expose a proper `UEFI QEMU DVD-ROM` / Windows EFI boot entry.
4. **Device Resource Constraints (e.g., Galaxy Tab A9 SM-X110)**:
   - On 4 GB RAM hosts (~1.1 GB free), never allocate >= 2 GB guest RAM blindly or Android LMKD will kill the process.
   - Full Windows 11 x64 requires 4 GB RAM, 64 GB storage, UEFI/Secure Boot, and TPM 2.0 (`swtpm` if emulated). Validate free internal storage before creating/expanding `qcow2` disks.
