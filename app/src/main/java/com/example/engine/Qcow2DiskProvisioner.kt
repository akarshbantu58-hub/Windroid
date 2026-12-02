package com.example.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Ensures persistent QCOW2 virtual hard disks exist and are never silently wiped.
 */
object Qcow2DiskProvisioner {

    private val QCOW2_MAGIC = byteArrayOf(0x51, 0x46, 0x49, 0xFB.toByte()) // "QFI\xfb"

    sealed class DiskResult {
        data class Ready(val file: File, val createdNew: Boolean, val detail: String) : DiskResult()
        data class Error(val message: String) : DiskResult()
    }

    fun ensureDiskReady(diskFile: File, virtualSizeGb: Int, qemuImgBinary: File?): DiskResult {
        if (diskFile.exists()) {
            return if (hasValidQcow2Header(diskFile)) {
                DiskResult.Ready(
                    file = diskFile,
                    createdNew = false,
                    detail = "Preserved existing persistent QCOW2 disk (${diskFile.length() / 1024} KB on host)."
                )
            } else {
                DiskResult.Error(
                    "Existing file ${diskFile.name} is not a valid QCOW2 image (refusing to overwrite user data)."
                )
            }
        }

        val parent = diskFile.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return DiskResult.Error("Unable to create VM storage directory: ${parent.absolutePath}")
        }

        // Prefer native qemu-img if bundled
        if (qemuImgBinary != null && qemuImgBinary.exists() && qemuImgBinary.canExecute()) {
            try {
                val proc = ProcessBuilder(
                    qemuImgBinary.absolutePath,
                    "create", "-f", "qcow2",
                    diskFile.absolutePath,
                    "${virtualSizeGb}G"
                )
                    .redirectErrorStream(true)
                    .start()
                val exit = proc.waitFor()
                if (exit == 0 && hasValidQcow2Header(diskFile)) {
                    return DiskResult.Ready(
                        file = diskFile,
                        createdNew = true,
                        detail = "Created ${virtualSizeGb} GB QCOW2 disk via qemu-img."
                    )
                }
            } catch (_: Exception) {
                // Fall back to pure-Kotlin sparse QCOW2 v3 header creation below
            }
        }

        return try {
            createEmptyQcow2V3(diskFile, virtualSizeGb.toLong() * 1024L * 1024L * 1024L)
            DiskResult.Ready(
                file = diskFile,
                createdNew = true,
                detail = "Created sparse ${virtualSizeGb} GB QCOW2 v3 disk (${diskFile.length() / 1024} KB initial footprint)."
            )
        } catch (e: Exception) {
            DiskResult.Error("Failed to create QCOW2 disk: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun hasValidQcow2Header(file: File): Boolean {
        if (!file.exists() || file.length() < 104) return false
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val magic = ByteArray(4)
                raf.readFully(magic)
                magic.contentEquals(QCOW2_MAGIC)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Writes a minimal valid QCOW2 version 3 image (64 KB cluster size, 1-cluster refcount table,
     * 1-cluster refcount block marking clusters 0..3 as allocated, and an empty L1 table).
     */
    private fun createEmptyQcow2V3(target: File, virtualSizeBytes: Long) {
        val clusterBits = 16 // 64 KB clusters
        val clusterSize = 1 shl clusterBits // 65536
        val refcountOrder = 4 // 16-bit refcounts

        // Layout:
        // Cluster 0 (0x00000): QCOW2 header
        // Cluster 1 (0x10000): Refcount table
        // Cluster 2 (0x20000): Refcount block
        // Cluster 3 (0x30000): L1 table
        val refcountTableOffset = clusterSize.toLong() * 1L
        val refcountBlockOffset = clusterSize.toLong() * 2L
        val l1TableOffset = clusterSize.toLong() * 3L

        // Each L2 table covers (clusterSize / 8) * clusterSize = 8192 * 65536 = 512 MB
        val l2Coverage = (clusterSize / 8).toLong() * clusterSize.toLong()
        val l1Size = ((virtualSizeBytes + l2Coverage - 1) / l2Coverage).toInt().coerceAtLeast(1)
        val l1Clusters = ((l1Size * 8) + clusterSize - 1) / clusterSize
        val totalAllocatedClusters = 3 + l1Clusters

        val totalFileSize = (3L + l1Clusters) * clusterSize.toLong()

        RandomAccessFile(target, "rw").use { raf ->
            raf.setLength(totalFileSize)

            // Header (104 bytes for QCOW2 v3)
            val header = ByteBuffer.allocate(104).order(ByteOrder.BIG_ENDIAN)
            header.put(QCOW2_MAGIC)                  // magic (0..3)
            header.putInt(3)                         // version = 3 (4..7)
            header.putLong(0L)                       // backing_file_offset (8..15)
            header.putInt(0)                         // backing_file_size (16..19)
            header.putInt(clusterBits)               // cluster_bits = 16 (20..23)
            header.putLong(virtualSizeBytes)         // size (24..31)
            header.putInt(0)                         // crypt_method = none (32..35)
            header.putInt(l1Size)                    // l1_size (36..39)
            header.putLong(l1TableOffset)            // l1_table_offset (40..47)
            header.putLong(refcountTableOffset)      // refcount_table_offset (48..55)
            header.putInt(1)                         // refcount_table_clusters = 1 (56..59)
            header.putInt(0)                         // nb_snapshots = 0 (60..63)
            header.putLong(0L)                       // snapshots_offset (64..71)
            header.putLong(0L)                       // incompatible_features (72..79)
            header.putLong(0L)                       // compatible_features (80..87)
            header.putLong(0L)                       // autoclear_features (88..95)
            header.putInt(refcountOrder)             // refcount_order = 4 (96..99)
            header.putInt(104)                       // header_length = 104 (100..103)

            raf.seek(0L)
            raf.write(header.array())

            // Refcount table entry 0 -> refcount block at cluster 2
            val rtEntry = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            rtEntry.putLong(refcountBlockOffset)
            raf.seek(refcountTableOffset)
            raf.write(rtEntry.array())

            // Refcount block: mark clusters 0 .. (totalAllocatedClusters - 1) as refcount=1
            val rbBytes = ByteBuffer.allocate(totalAllocatedClusters * 2).order(ByteOrder.BIG_ENDIAN)
            repeat(totalAllocatedClusters) {
                rbBytes.putShort(1)
            }
            raf.seek(refcountBlockOffset)
            raf.write(rbBytes.array())
        }
    }
}
