package com.example.engine

import android.content.Context
import java.io.File

/**
 * Locates bundled QEMU binaries in `nativeLibraryDir` and UEFI OVMF firmware in `assets/firmware/`
 * or `filesDir/firmware/`, copying writable per-VM NVRAM vars without clobbering existing state.
 */
class QemuRuntimeLocator(private val context: Context) {

    data class FirmwareFiles(
        val ovmfCode: File,
        val ovmfVars: File
    )

    fun findQemuBinary(): File? {
        val nativePath = context.applicationInfo.nativeLibraryDir?.takeIf { it.isNotBlank() } ?: return null
        val nativeDir = File(nativePath)
        val candidates = listOf(
            "libqemu-system-x86_64.so",
            "libqemu_system_x86_64.so",
            "libqubevm_qemu.so"
        )
        return candidates
            .map { File(nativeDir, it) }
            .firstOrNull { it.exists() && it.canExecute() }
    }

    fun findQemuImgBinary(): File? {
        val nativePath = context.applicationInfo.nativeLibraryDir?.takeIf { it.isNotBlank() } ?: return null
        val nativeDir = File(nativePath)
        val candidates = listOf("libqemu-img.so", "libqemu_img.so")
        return candidates
            .map { File(nativeDir, it) }
            .firstOrNull { it.exists() && it.canExecute() }
    }

    fun hasOvmfCodeAssetOrFile(): Boolean {
        val fwDir = File(context.filesDir, "firmware")
        if (File(fwDir, "OVMF_CODE.fd").exists() || File(fwDir, "OVMF_CODE_4M.fd").exists()) {
            return true
        }
        return listAssetNames("firmware").any {
            it == "OVMF_CODE.fd" || it == "OVMF_CODE_4M.fd"
        }
    }

    fun hasOvmfVarsAssetOrFile(): Boolean {
        val fwDir = File(context.filesDir, "firmware")
        if (File(fwDir, "OVMF_VARS.fd").exists() || File(fwDir, "OVMF_VARS_4M.fd").exists()) {
            return true
        }
        return listAssetNames("firmware").any {
            it == "OVMF_VARS.fd" || it == "OVMF_VARS_4M.fd"
        }
    }

    fun prepareFirmwareFiles(): FirmwareFiles? {
        val fwDir = File(context.filesDir, "firmware")
        if (!fwDir.exists() && !fwDir.mkdirs()) return null

        copyAssetTree("firmware", fwDir)

        val assetNames = listAssetNames("firmware")

        val codeAsset = when {
            "OVMF_CODE_4M.fd" in assetNames -> "OVMF_CODE_4M.fd"
            "OVMF_CODE.fd" in assetNames -> "OVMF_CODE.fd"
            else -> null
        }

        val varsAsset = when {
            "OVMF_VARS_4M.fd" in assetNames -> "OVMF_VARS_4M.fd"
            "OVMF_VARS.fd" in assetNames -> "OVMF_VARS.fd"
            else -> null
        }

        val targetCode = when {
            codeAsset != null -> File(fwDir, codeAsset)
            File(fwDir, "OVMF_CODE_4M.fd").exists() -> File(fwDir, "OVMF_CODE_4M.fd")
            else -> File(fwDir, "OVMF_CODE.fd")
        }
        if (!targetCode.exists() && codeAsset != null) {
            copyAsset("firmware/$codeAsset", targetCode)
        }

        val targetVars = when {
            File(fwDir, "OVMF_VARS.fd").exists() -> File(fwDir, "OVMF_VARS.fd")
            File(fwDir, "OVMF_VARS_4M.fd").exists() -> File(fwDir, "OVMF_VARS_4M.fd")
            else -> File(fwDir, "OVMF_VARS.fd")
        }
        // Preserve writable UEFI NVRAM across VM restarts! Only copy if missing.
        if (!targetVars.exists() && varsAsset != null) {
            copyAsset("firmware/$varsAsset", targetVars)
        }

        return if (targetCode.exists() && targetVars.exists()) {
            FirmwareFiles(ovmfCode = targetCode, ovmfVars = targetVars)
        } else {
            null
        }
    }

    private fun copyAssetTree(assetDir: String, destDir: File) {
        val entries = listAssetNames(assetDir)
        for (name in entries) {
            if (name == "OVMF_VARS.fd" || name == "OVMF_VARS_4M.fd") continue
            val childAssetPath = "$assetDir/$name"
            val subEntries = listAssetNames(childAssetPath)
            val target = File(destDir, name)
            if (subEntries.isNotEmpty()) {
                if (!target.exists()) target.mkdirs()
                copyAssetTree(childAssetPath, target)
            } else if (!target.exists()) {
                runCatching { copyAsset(childAssetPath, target) }
            }
        }
    }

    private fun listAssetNames(dir: String): Set<String> {
        return try {
            context.assets.list(dir)?.toSet().orEmpty()
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun copyAsset(assetPath: String, dest: File) {
        context.assets.open(assetPath).use { input ->
            dest.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }
}
