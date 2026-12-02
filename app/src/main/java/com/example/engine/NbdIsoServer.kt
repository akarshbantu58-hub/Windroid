package com.example.engine

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-Kotlin read-only Network Block Device (NBD) server bound to 127.0.0.1.
 *
 * Allows QEMU (`file=nbd://127.0.0.1:<port>`) to stream multi-gigabyte Windows ISOs
 * directly from an Android SAF `ParcelFileDescriptor` (`FileChannel`) with random-access
 * `pread` semantics — zero 3 GB file copy required on tight-storage tablets.
 */
class NbdIsoServer(
    private val channel: FileChannel,
    private val exportSize: Long,
    private val extraClosable: Closeable? = null,
    private val onLog: (String) -> Unit = {}
) : Closeable {

    private val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    private val running = AtomicBoolean(true)
    private val clientSockets = CopyOnWriteArrayList<Socket>()
    private val channelLock = Any()

    val port: Int get() = serverSocket.localPort
    val nbdUri: String get() = "nbd://127.0.0.1:$port"

    private val acceptThread = Thread({
        while (running.get()) {
            try {
                val client = serverSocket.accept()
                client.tcpNoDelay = true
                clientSockets.add(client)
                Thread({
                    try {
                        handleClient(client)
                    } catch (_: Exception) {
                    } finally {
                        clientSockets.remove(client)
                        runCatching { client.close() }
                    }
                }, "windroid-nbd-client").apply {
                    isDaemon = true
                    start()
                }
            } catch (_: Exception) {
                if (running.get()) {
                    onLog("NBD accept loop stopped.")
                }
                break
            }
        }
    }, "windroid-nbd-accept").apply {
        isDaemon = true
        start()
    }

    private fun handleClient(socket: Socket) {
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

        // 1. Server Greeting (Fixed Newstyle + No Zeroes)
        output.writeLong(NBD_MAGIC)
        output.writeLong(IHAVEOPT)
        output.writeShort(NBD_FLAG_FIXED_NEWSTYLE or NBD_FLAG_NO_ZEROES)
        output.flush()

        val clientFlags = input.readInt()
        val clientNoZeroes = (clientFlags and NBD_FLAG_C_NO_ZEROES) != 0

        // 2. Option Negotiation Phase
        var inTransmission = false
        while (!inTransmission && running.get()) {
            val optMagic = try {
                input.readLong()
            } catch (_: EOFException) {
                return
            }
            if (optMagic != IHAVEOPT) {
                return
            }
            val option = input.readInt()
            val optLen = input.readInt().coerceIn(0, 1024 * 1024)
            val optData = ByteArray(optLen)
            if (optLen > 0) {
                input.readFully(optData)
            }

            val txFlags = NBD_FLAG_HAS_FLAGS or NBD_FLAG_READ_ONLY

            when (option) {
                NBD_OPT_EXPORT_NAME -> {
                    output.writeLong(exportSize)
                    output.writeShort(txFlags)
                    if (!clientNoZeroes) {
                        output.write(ByteArray(124))
                    }
                    output.flush()
                    inTransmission = true
                }

                NBD_OPT_ABORT -> {
                    writeOptionReply(output, option, NBD_REP_ACK, ByteArray(0))
                    output.flush()
                    return
                }

                NBD_OPT_LIST -> {
                    // Advertise a single default export ""
                    val payload = ByteBuffer.allocate(4).putInt(0).array()
                    writeOptionReply(output, option, NBD_REP_SERVER, payload)
                    writeOptionReply(output, option, NBD_REP_ACK, ByteArray(0))
                    output.flush()
                }

                NBD_OPT_INFO, NBD_OPT_GO -> {
                    // Send NBD_INFO_EXPORT (type 0): u16 type + u64 size + u16 txFlags = 12 bytes
                    val exportInfo = ByteBuffer.allocate(12).apply {
                        putShort(NBD_INFO_EXPORT.toShort())
                        putLong(exportSize)
                        putShort(txFlags.toShort())
                    }.array()
                    writeOptionReply(output, option, NBD_REP_INFO, exportInfo)

                    // Send NBD_INFO_BLOCK_SIZE (type 3): u16 type + 3x u32 sizes = 14 bytes
                    val blockInfo = ByteBuffer.allocate(14).apply {
                        putShort(NBD_INFO_BLOCK_SIZE.toShort())
                        putInt(512)
                        putInt(4096)
                        putInt(MAX_READ_CHUNK)
                    }.array()
                    writeOptionReply(output, option, NBD_REP_INFO, blockInfo)

                    writeOptionReply(output, option, NBD_REP_ACK, ByteArray(0))
                    output.flush()
                    if (option == NBD_OPT_GO) {
                        inTransmission = true
                    }
                }

                else -> {
                    writeOptionReply(output, option, NBD_REP_ERR_UNSUP, ByteArray(0))
                    output.flush()
                }
            }
        }

        // 3. Transmission Phase
        val readBuf = ByteArray(256 * 1024)
        while (running.get() && !socket.isClosed) {
            val reqMagic = try {
                input.readInt()
            } catch (_: EOFException) {
                break
            }
            if (reqMagic != NBD_REQUEST_MAGIC) {
                break
            }
            input.readUnsignedShort() // cmdFlags
            val cmdType = input.readUnsignedShort()
            val handle = input.readLong()
            val offset = input.readLong()
            val length = input.readInt().toLong() and 0xFFFFFFFFL

            when (cmdType) {
                NBD_CMD_READ -> {
                    if (offset < 0L || length > MAX_READ_CHUNK || offset + length > exportSize) {
                        writeSimpleReply(output, NBD_ERR_IO, handle)
                        output.flush()
                    } else {
                        writeSimpleReply(output, 0, handle)
                        var remaining = length.toInt()
                        var pos = offset
                        while (remaining > 0) {
                            val toRead = minOf(remaining, readBuf.size)
                            val bb = ByteBuffer.wrap(readBuf, 0, toRead)
                            synchronized(channelLock) {
                                while (bb.hasRemaining()) {
                                    val n = channel.read(bb, pos + bb.position())
                                    if (n < 0) break
                                }
                            }
                            // Zero-fill trailing bytes if EOF happened prematurely
                            while (bb.hasRemaining()) {
                                bb.put(0)
                            }
                            output.write(readBuf, 0, toRead)
                            pos += toRead
                            remaining -= toRead
                        }
                        output.flush()
                    }
                }

                NBD_CMD_WRITE -> {
                    // Drain incoming write bytes so stream stays framed, then reply EPERM
                    var toSkip = length
                    while (toSkip > 0) {
                        val chunk = minOf(toSkip, readBuf.size.toLong()).toInt()
                        input.readFully(readBuf, 0, chunk)
                        toSkip -= chunk
                    }
                    writeSimpleReply(output, NBD_ERR_PERM, handle)
                    output.flush()
                }

                NBD_CMD_DISC -> {
                    break
                }

                NBD_CMD_FLUSH -> {
                    writeSimpleReply(output, 0, handle)
                    output.flush()
                }

                NBD_CMD_TRIM, NBD_CMD_WRITE_ZEROES -> {
                    writeSimpleReply(output, NBD_ERR_PERM, handle)
                    output.flush()
                }

                else -> {
                    writeSimpleReply(output, NBD_ERR_INVAL, handle)
                    output.flush()
                }
            }
        }
    }

    private fun writeOptionReply(
        output: DataOutputStream,
        option: Int,
        replyType: Int,
        payload: ByteArray
    ) {
        output.writeLong(NBD_REP_MAGIC)
        output.writeInt(option)
        output.writeInt(replyType)
        output.writeInt(payload.size)
        if (payload.isNotEmpty()) {
            output.write(payload)
        }
    }

    private fun writeSimpleReply(output: DataOutputStream, error: Int, handle: Long) {
        output.writeInt(NBD_SIMPLE_REPLY_MAGIC)
        output.writeInt(error)
        output.writeLong(handle)
    }

    override fun close() {
        if (!running.compareAndSet(true, false)) {
            return
        }
        clientSockets.forEach { runCatching { it.close() } }
        clientSockets.clear()
        runCatching { serverSocket.close() }
        runCatching { channel.close() }
        runCatching { extraClosable?.close() }
        runCatching { acceptThread.interrupt() }
    }

    companion object {
        private const val NBD_MAGIC = 0x4e42444d41474943L // "NBDMAGIC"
        private const val IHAVEOPT = 0x49484156454f5054L  // "IHAVEOPT"
        private const val NBD_REP_MAGIC = 0x0003e889045565a9L
        private const val NBD_REQUEST_MAGIC = 0x25609513
        private const val NBD_SIMPLE_REPLY_MAGIC = 0x67446698

        private const val NBD_FLAG_FIXED_NEWSTYLE = 1 shl 0
        private const val NBD_FLAG_NO_ZEROES = 1 shl 1
        private const val NBD_FLAG_C_NO_ZEROES = 1 shl 1

        private const val NBD_FLAG_HAS_FLAGS = 1 shl 0
        private const val NBD_FLAG_READ_ONLY = 1 shl 1

        private const val NBD_OPT_EXPORT_NAME = 1
        private const val NBD_OPT_ABORT = 2
        private const val NBD_OPT_LIST = 3
        private const val NBD_OPT_INFO = 6
        private const val NBD_OPT_GO = 7

        private const val NBD_REP_ACK = 1
        private const val NBD_REP_SERVER = 2
        private const val NBD_REP_INFO = 3
        private const val NBD_REP_ERR_UNSUP = 0x80000001.toInt()

        private const val NBD_INFO_EXPORT = 0
        private const val NBD_INFO_BLOCK_SIZE = 3

        private const val NBD_CMD_READ = 0
        private const val NBD_CMD_WRITE = 1
        private const val NBD_CMD_DISC = 2
        private const val NBD_CMD_FLUSH = 3
        private const val NBD_CMD_TRIM = 4
        private const val NBD_CMD_WRITE_ZEROES = 6

        private const val NBD_ERR_PERM = 1
        private const val NBD_ERR_IO = 5
        private const val NBD_ERR_INVAL = 22

        private const val MAX_READ_CHUNK = 4 * 1024 * 1024
    }
}
