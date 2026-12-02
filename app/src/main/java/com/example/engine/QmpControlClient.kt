package com.example.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Real QEMU Machine Protocol (QMP) client over loopback TCP (`127.0.0.1:4444`).
 */
class QmpControlClient(
    private val host: String = "127.0.0.1",
    private val port: Int = 4444
) {
    suspend fun executeCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1500)
                socket.soTimeout = 2000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))

                // Read QMP greeting
                reader.readLine()

                // Negotiate capabilities
                writer.write("{\"execute\":\"qmp_capabilities\"}\r\n")
                writer.flush()
                reader.readLine()

                // Execute target command
                writer.write("{\"execute\":\"$command\"}\r\n")
                writer.flush()
                reader.readLine() ?: "{\"return\":{}}"
            }
        }
    }
}
