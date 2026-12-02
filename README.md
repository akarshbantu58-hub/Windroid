# WINDROID-11 Companion App (Android Kotlin + Jetpack Compose)

A Fluent 2 / Windows 11-inspired native Android companion control center for **WINDROID-11**, designed to configure, validate, inspect, and control an x86_64 QEMU/QubeVM Windows virtual machine on ARM64 Android tablets and phones.

> **Honest Engine Status:** This companion build includes the complete native Android UI, DataStore persistence, real Android OS RAM/storage telemetry, Storage Access Framework (SAF) ISO-9660/El Torito inspector, virtual HID keyboard/touch input deck, diagnostics exporter, and the `VmEngineBridge` contract. It ships with `DisconnectedNativeEngineBridge` until the native QEMU/QubeVM JNI libraries and OVMF firmware binaries are linked—it never simulates or fakes a Windows boot.

## Key Screens

1. **Dashboard**: Fluent Mica/Acrylic overview, live VM & Engine Bridge badges, guest profile summary, real Android host RAM & storage meters, Windows 11 compatibility evaluation, and recent activity feed.
2. **Virtual Machine**: Lifecycle controls (`Start`, `Pause`, `Resume`, `Restart`, `Shutdown` with confirmation dialogs), Android SAF `.iso` picker & ISO-9660/El Torito header validator, persistent `qcow2` disk & UEFI `OVMF_CODE`/`OVMF_VARS` boot priority, pre-flight checklist, and live planned QEMU command line.
3. **Windows Display**: Responsive guest display surface with scaling modes (`Fit`, `Fill`, `1:1`), honest disconnected display state, Direct Touch / Trackpad capture, and full tactile virtual HID keyboard (`Ctrl`, `Alt`, `Shift`, `Win`, `Tab`, `Esc`, `Enter`, `Backspace`, arrows, `F1–F12`, `Ctrl+Alt+Del`, and optional `A–Z`/`0–9` EFI pad).
4. **Settings**: DataStore-persisted guest RAM (validated against real free host RAM), vCPU count, disk capacity, display resolution/scaling, keyboard & touch options, and Dark (default) / Light / System themes.
5. **Diagnostics**: App version & Android hardware info, VM startup error reporting, filterable timestamped logs, one-tap sanitized clipboard Diagnostic Report export, and troubleshooting guides.

## Build & Verification

```bash
# Build debug APK
gradle :app:assembleDebug

# Run unit & Robolectric tests
gradle :app:testDebugUnitTest
```

## Native Engine Integration

See [docs/NATIVE_INTEGRATION.md](docs/NATIVE_INTEGRATION.md) for the exact `VmEngineBridge` API contract and QEMU/OVMF/SAF requirements.
