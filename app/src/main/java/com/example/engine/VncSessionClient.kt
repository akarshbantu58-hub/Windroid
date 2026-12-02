package com.example.engine

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin RFB 3.8 (VNC) client connecting to QEMU's `-display vnc=127.0.0.1:0` (`127.0.0.1:5900`).
 * Decodes live framebuffer updates into `ImageBitmap` and dispatches X11 KeyEvents & PointerEvents.
 */
class VncSessionClient(
    private val host: String = "127.0.0.1",
    private val port: Int = 5900
) {
    private val _framebuffer = MutableStateFlow<ImageBitmap?>(null)
    val framebuffer: StateFlow<ImageBitmap?> = _framebuffer.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var sessionJob: Job? = null
    private val writeLock = Any()

    @Volatile
    private var fbWidth = 1280

    @Volatile
    private var fbHeight = 800

    @Volatile
    private var pixelBuffer = IntArray(fbWidth * fbHeight)

    fun connect(scope: CoroutineScope, onLog: (String) -> Unit) {
        disconnect()
        sessionJob = scope.launch(Dispatchers.IO) {
            // Retry briefly while QEMU initializes VNC server
            var connectedSocket: Socket? = null
            for (attempt in 1..15) {
                if (!isActive) return@launch
                try {
                    val s = Socket()
                    s.connect(InetSocketAddress(host, port), 800)
                    s.soTimeout = 5000
                    connectedSocket = s
                    break
                } catch (_: Exception) {
                    delay(250)
                }
            }

            if (connectedSocket == null) {
                onLog("VNC socket $host:$port did not open in time.")
                return@launch
            }

            try {
                socket = connectedSocket
                val input = DataInputStream(BufferedInputStream(connectedSocket.getInputStream()))
                val out = DataOutputStream(BufferedOutputStream(connectedSocket.getOutputStream()))
                output = out

                // 1. ProtocolVersion handshake
                val versionBytes = ByteArray(12)
                input.readFully(versionBytes)
                out.write("RFB 003.008\n".toByteArray(StandardCharsets.US_ASCII))
                out.flush()

                // 2. Security handshake (expect SecurityType 1 = None)
                val numSecTypes = input.readUnsignedByte()
                if (numSecTypes == 0) {
                    val reasonLen = input.readInt().coerceIn(0, 4096)
                    val reason = ByteArray(reasonLen)
                    input.readFully(reason)
                    onLog("VNC security error: ${String(reason)}")
                    disconnect()
                    return@launch
                }
                val secTypes = ByteArray(numSecTypes)
                input.readFully(secTypes)
                if (!secTypes.contains(1.toByte())) {
                    onLog("VNC server does not offer None security type.")
                    disconnect()
                    return@launch
                }
                out.writeByte(1)
                out.flush()

                val secResult = input.readInt()
                if (secResult != 0) {
                    onLog("VNC security negotiation failed ($secResult).")
                    disconnect()
                    return@launch
                }

                // 3. ClientInit (shared = 1)
                out.writeByte(1)
                out.flush()

                // 4. ServerInit
                fbWidth = input.readUnsignedShort().coerceAtLeast(1)
                fbHeight = input.readUnsignedShort().coerceAtLeast(1)
                pixelBuffer = IntArray(fbWidth * fbHeight)

                // Skip server default 16-byte PixelFormat
                val serverPf = ByteArray(16)
                input.readFully(serverPf)
                val nameLen = input.readInt().coerceIn(0, 4096)
                val nameBytes = ByteArray(nameLen)
                input.readFully(nameBytes)

                // 5. SetPixelFormat: 32bpp, depth 24, little-endian, true-color, RGB 8-8-8
                synchronized(writeLock) {
                    out.writeByte(0) // SetPixelFormat
                    out.write(ByteArray(3))
                    out.writeByte(32) // bpp
                    out.writeByte(24) // depth
                    out.writeByte(0)  // big-endian = 0 (little)
                    out.writeByte(1)  // true-color = 1
                    out.writeShort(255) // red max
                    out.writeShort(255) // green max
                    out.writeShort(255) // blue max
                    out.writeByte(16) // red shift
                    out.writeByte(8)  // green shift
                    out.writeByte(0)  // blue shift
                    out.write(ByteArray(3)) // padding

                    // 6. SetEncodings: Raw (0) + DesktopSize (-223)
                    out.writeByte(2)
                    out.writeByte(0)
                    out.writeShort(2)
                    out.writeInt(0)
                    out.writeInt(-223)
                    out.flush()
                }

                _connected.value = true
                onLog("VNC framebuffer connected (${fbWidth}x${fbHeight}).")

                var incremental = false
                while (isActive && !connectedSocket.isClosed) {
                    requestFramebufferUpdate(out, incremental)
                    incremental = true

                    var gotFrameUpdate = false
                    while (!gotFrameUpdate && isActive && !connectedSocket.isClosed) {
                        val msgType = input.readUnsignedByte()
                        when (msgType) {
                            0 -> { // FramebufferUpdate
                                input.readUnsignedByte() // padding
                                val rectCount = input.readUnsignedShort()
                                for (i in 0 until rectCount) {
                                    val x = input.readUnsignedShort()
                                    val y = input.readUnsignedShort()
                                    val w = input.readUnsignedShort()
                                    val h = input.readUnsignedShort()
                                    val encoding = input.readInt()
                                    when (encoding) {
                                        0 -> decodeRawRect(input, x, y, w, h)
                                        -223 -> {
                                            fbWidth = w.coerceAtLeast(1)
                                            fbHeight = h.coerceAtLeast(1)
                                            pixelBuffer = IntArray(fbWidth * fbHeight)
                                            incremental = false
                                        }
                                        else -> {
                                            onLog("Unsupported VNC encoding $encoding; disconnecting.")
                                            disconnect()
                                            return@launch
                                        }
                                    }
                                }
                                publishBitmap()
                                gotFrameUpdate = true
                            }
                            1 -> { // SetColourMapEntries
                                input.readUnsignedByte()
                                input.readUnsignedShort()
                                val nColors = input.readUnsignedShort()
                                input.skipBytes(nColors * 6)
                            }
                            2 -> { /* Bell */ }
                            3 -> { // ServerCutText
                                input.read(ByteArray(3))
                                val len = input.readInt().coerceIn(0, 65536)
                                input.skipBytes(len)
                            }
                        }
                    }
                    delay(33)
                }
            } catch (e: Exception) {
                if (isActive) {
                    onLog("VNC stream ended: ${e.message ?: e.javaClass.simpleName}")
                }
            } finally {
                _connected.value = false
                _framebuffer.value = null
            }
        }
    }

    private fun requestFramebufferUpdate(out: DataOutputStream, incremental: Boolean) {
        synchronized(writeLock) {
            out.writeByte(3) // FramebufferUpdateRequest
            out.writeByte(if (incremental) 1 else 0)
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(fbWidth)
            out.writeShort(fbHeight)
            out.flush()
        }
    }

    private fun decodeRawRect(input: DataInputStream, x: Int, y: Int, w: Int, h: Int) {
        val rowBytes = ByteArray(w * 4)
        val intBuf = ByteBuffer.wrap(rowBytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        for (row in 0 until h) {
            input.readFully(rowBytes)
            val dstY = y + row
            if (dstY in 0 until fbHeight) {
                intBuf.rewind()
                for (col in 0 until w) {
                    val dstX = x + col
                    val rgb = intBuf.get()
                    if (dstX in 0 until fbWidth) {
                        pixelBuffer[dstY * fbWidth + dstX] = rgb or (0xFF shl 24)
                    }
                }
            }
        }
    }

    private fun publishBitmap() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && fbWidth > 0 && fbHeight > 0) {
            val bmp = Bitmap.createBitmap(pixelBuffer, fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
            _framebuffer.value = bmp.asImageBitmap()
        } else if (fbWidth > 0 && fbHeight > 0) {
            val bmp = Bitmap.createBitmap(pixelBuffer, fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
            _framebuffer.value = bmp.asImageBitmap()
        }
    }

    fun sendKeyEvent(event: GuestKeyEvent): Boolean {
        val out = output ?: return false
        if (!_connected.value) return false
        val keysym = linuxKeyToX11Keysym(event.keyLabel, event.linuxKeyCode)
        return try {
            synchronized(writeLock) {
                if (event.ctrl) writeRfbKey(out, 0xFFE3, true)
                if (event.alt) writeRfbKey(out, 0xFFE9, true)
                if (event.shift) writeRfbKey(out, 0xFFE1, true)
                if (event.win) writeRfbKey(out, 0xFFEB, true)

                writeRfbKey(out, keysym, true)
                writeRfbKey(out, keysym, false)

                if (event.win) writeRfbKey(out, 0xFFEB, false)
                if (event.shift) writeRfbKey(out, 0xFFE1, false)
                if (event.alt) writeRfbKey(out, 0xFFE9, false)
                if (event.ctrl) writeRfbKey(out, 0xFFE3, false)
                out.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendPointerEvent(event: GuestPointerEvent): Boolean {
        val out = output ?: return false
        if (!_connected.value) return false
        val px = (event.normalizedX * fbWidth).toInt().coerceIn(0, (fbWidth - 1).coerceAtLeast(0))
        val py = (event.normalizedY * fbHeight).toInt().coerceIn(0, (fbHeight - 1).coerceAtLeast(0))
        return try {
            synchronized(writeLock) {
                when (event.action) {
                    PointerAction.MOVE -> writeRfbPointer(out, 0, px, py)
                    PointerAction.DOWN -> writeRfbPointer(out, 1, px, py)
                    PointerAction.UP -> writeRfbPointer(out, 0, px, py)
                    PointerAction.CLICK -> {
                        writeRfbPointer(out, 1, px, py)
                        writeRfbPointer(out, 0, px, py)
                    }
                    PointerAction.RIGHT_CLICK -> {
                        writeRfbPointer(out, 4, px, py)
                        writeRfbPointer(out, 0, px, py)
                    }
                }
                out.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun writeRfbKey(out: DataOutputStream, keysym: Int, down: Boolean) {
        out.writeByte(4) // KeyEvent
        out.writeByte(if (down) 1 else 0)
        out.writeShort(0)
        out.writeInt(keysym)
    }

    private fun writeRfbPointer(out: DataOutputStream, mask: Int, x: Int, y: Int) {
        out.writeByte(5) // PointerEvent
        out.writeByte(mask)
        out.writeShort(x)
        out.writeShort(y)
    }

    fun disconnect() {
        sessionJob?.cancel()
        sessionJob = null
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        output = null
        _connected.value = false
        _framebuffer.value = null
    }

    companion object {
        fun linuxKeyToX11Keysym(label: String, linuxCode: Int): Int {
            return when (label) {
                "Esc" -> 0xFF1B
                "Tab" -> 0xFF09
                "Enter" -> 0xFF0D
                "Backspace" -> 0xFF08
                "Del" -> 0xFFFF
                "Space" -> 0x0020
                "Up" -> 0xFF52
                "Down" -> 0xFF54
                "Left" -> 0xFF51
                "Right" -> 0xFF53
                "F1" -> 0xFFBE
                "F2" -> 0xFFBF
                "F3" -> 0xFFC0
                "F4" -> 0xFFC1
                "F5" -> 0xFFC2
                "F6" -> 0xFFC3
                "F7" -> 0xFFC4
                "F8" -> 0xFFC5
                "F9" -> 0xFFC6
                "F10" -> 0xFFC7
                "F11" -> 0xFFC8
                "F12" -> 0xFFC9
                else -> if (label.length == 1) label[0].code else (0xFF00 or linuxCode)
            }
        }
    }
}
