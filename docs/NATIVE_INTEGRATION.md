# Native Android QEMU Integration (`AndroidQemuEngineBridge`)

**WINDROID-11** already includes `AndroidQemuEngineBridge`, `QemuRuntimeLocator`, `Qcow2DiskProvisioner`, `QmpControlClient`, and `VncSessionClient` (RFB 3.8 framebuffer + X11 keyboard + pointer).

## What Is Already Wired in Kotlin

1. **QEMU Process & Native Library Discovery (`QemuRuntimeLocator`)**:
   - Scans `context.applicationInfo.nativeLibraryDir` (`extractNativeLibs="true"` in `AndroidManifest.xml`) for `libqemu-system-x86_64.so` (or `libqemu_system_x86_64.so`).
   - Extracts `OVMF_CODE_4M.fd` / `OVMF_CODE.fd` (read-only) and `OVMF_VARS_4M.fd` / `OVMF_VARS.fd` (copied once per VM and preserved across restarts) from `assets/firmware/` into `filesDir/firmware/`.
2. **Persistent QCOW2 Virtual Disk (`Qcow2DiskProvisioner`)**:
   - Preserves existing `filesDir/vm/windows11_x64.qcow2` disks (checking `QFI\xfb` magic).
   - Creates a valid sparse QCOW2 v3 image when none exists.
3. **Seekable ISO Staging (`AndroidQemuEngineBridge`)**:
   - Stages the SAF-picked `content://` ISO into `filesDir/isos/` after checking free internal storage so QEMU gets a seekable POSIX file path attached to `ich9-ahci` (`ide-cd`, `bootindex=0` when `ISO_FIRST`).
4. **Live Display & HID Input (`VncSessionClient` + `QmpControlClient`)**:
   - Connects to QEMU `-display vnc=127.0.0.1:0` (`127.0.0.1:5900`) for live framebuffer rendering and keyboard/mouse input.
   - Connects to `-qmp tcp:127.0.0.1:4444,server=on,wait=off` for `stop`, `cont`, `system_reset`, `system_powerdown`, and `quit`.

## Remaining Native Files Needed to Execute QEMU on ARM64

To turn `Native Engine Disconnected` into `QEMU Binary Linked` without changing Kotlin code:

1. **UEFI Firmware (`app/src/main/assets/firmware/`)**:
   - Already automated in `.github/workflows/android-apk.yml` via Ubuntu's `ovmf` package (`OVMF_CODE_4M.fd` + `OVMF_VARS_4M.fd`).
2. **ARM64 Android QEMU Binary & Shared Libraries (`app/src/main/jniLibs/arm64-v8a/`)**:
   - Place the ARM64 Android-compiled `qemu-system-x86_64` ELF executable named **`libqemu-system-x86_64.so`** alongside its required Android NDK shared `.so` dependencies (e.g., `libglib-2.0.so`, `libpixman-1.so`, `libslirp.so`, `libz.so`, etc., built against Android bionic with `DT_SONAME` / `RUNPATH=$ORIGIN` or `nativeLibraryDir`).
   - Once `libqemu-system-x86_64.so` and `OVMF_CODE*.fd` / `OVMF_VARS*.fd` are present in the APK, `AndroidQemuEngineBridge` automatically detects and runs QEMU.
