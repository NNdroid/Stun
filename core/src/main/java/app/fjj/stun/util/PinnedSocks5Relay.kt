package app.fjj.stun.util

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A loopback-only SOCKS5 bridge that pins the destination of one HTTPS request.
 *
 * OkHttp's SOCKS route uses an unresolved InetSocketAddress and delegates hostname
 * resolution to the SOCKS server. Its Dns implementation is therefore not consulted.
 * This bridge accepts only the expected origin, then issues the upstream SOCKS CONNECT
 * using one of the already validated numeric addresses. The TLS connection remains
 * owned by OkHttp and continues to use the original URL hostname for SNI and verification.
 */
internal class PinnedSocks5Relay private constructor(
    private val server: ServerSocket,
    private val upstreamPort: Int,
    private val expectedHost: String,
    private val expectedPort: Int,
    private val addresses: List<InetAddress>,
    private val username: String?,
    private val password: String?
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val workers: ExecutorService = Executors.newCachedThreadPool { task ->
        Thread(task, "stun-pinned-socks-worker").apply { isDaemon = true }
    }
    val port: Int get() = server.localPort

    private val acceptThread = Thread({
        while (!closed.get()) {
            try {
                val client = server.accept()
                workers.execute { handle(client) }
            } catch (_: SocketException) {
                if (!closed.get()) close()
                break
            } catch (_: IOException) {
                if (!closed.get()) close()
                break
            }
        }
    }, "stun-pinned-socks-accept").apply {
        isDaemon = true
        start()
    }

    private fun handle(client: Socket) {
        client.use { local ->
            local.soTimeout = HANDSHAKE_TIMEOUT_MS
            val input = local.getInputStream()
            val output = local.getOutputStream()
            try {
                // Negotiate no-auth on this ephemeral, loopback-only bridge.
                if (readU8(input) != SOCKS_VERSION) throw IOException("Invalid SOCKS version")
                val methodCount = readU8(input)
                val methods = ByteArray(methodCount)
                readFully(input, methods)
                if (methods.none { (it.toInt() and 0xff) == METHOD_NONE }) {
                    output.write(byteArrayOf(SOCKS_VERSION.toByte(), METHOD_UNAVAILABLE.toByte()))
                    output.flush()
                    return
                }
                output.write(byteArrayOf(SOCKS_VERSION.toByte(), METHOD_NONE.toByte()))
                output.flush()

                if (readU8(input) != SOCKS_VERSION) throw IOException("Invalid SOCKS request version")
                val command = readU8(input)
                readU8(input) // RSV
                val addressType = readU8(input)
                val requestedHost = when (addressType) {
                    ATYP_IPV4 -> InetAddress.getByAddress(ByteArray(4).also { readFully(input, it) }).hostAddress
                    ATYP_IPV6 -> InetAddress.getByAddress(ByteArray(16).also { readFully(input, it) }).hostAddress
                    ATYP_DOMAIN -> {
                        val length = readU8(input)
                        val bytes = ByteArray(length)
                        readFully(input, bytes)
                        String(bytes, StandardCharsets.US_ASCII)
                    }
                    else -> throw IOException("Unsupported SOCKS address type")
                }
                val requestedPort = (readU8(input) shl 8) or readU8(input)
                if (command != CMD_CONNECT || requestedPort != expectedPort ||
                    !sameHost(requestedHost, expectedHost)
                ) {
                    writeReply(output, REP_NOT_ALLOWED)
                    return
                }

                var upstream: Socket? = null
                for (address in addresses) {
                    val candidate = runCatching { connectUpstream(address) }.getOrNull()
                    if (candidate != null) {
                        upstream = candidate
                        break
                    }
                }
                val remote = upstream
                if (remote == null) {
                    writeReply(output, REP_HOST_UNREACHABLE)
                    return
                }
                remote.use { socket ->
                    local.soTimeout = 0
                    socket.soTimeout = 0
                    writeReply(output, REP_SUCCEEDED)
                    relay(local, socket)
                }
            } catch (_: Exception) {
                runCatching { writeReply(output, REP_GENERAL_FAILURE) }
            }
        }
    }

    private fun connectUpstream(address: InetAddress): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), upstreamPort), CONNECT_TIMEOUT_MS)
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            val input = socket.getInputStream()
            val output = socket.getOutputStream()

            val authRequired = !username.isNullOrEmpty() && !password.isNullOrEmpty()
            output.write(if (authRequired) {
                byteArrayOf(SOCKS_VERSION.toByte(), 1, METHOD_USER_PASSWORD.toByte())
            } else {
                byteArrayOf(SOCKS_VERSION.toByte(), 1, METHOD_NONE.toByte())
            })
            output.flush()
            if (readU8(input) != SOCKS_VERSION) throw IOException("Invalid upstream SOCKS greeting")
            val method = readU8(input)
            if (authRequired) {
                if (method != METHOD_USER_PASSWORD) throw IOException("Upstream SOCKS authentication method rejected")
                val user = username!!.toByteArray(StandardCharsets.UTF_8)
                val pass = password!!.toByteArray(StandardCharsets.UTF_8)
                if (user.size !in 1..255 || pass.size !in 1..255) throw IOException("Invalid SOCKS credentials length")
                output.write(byteArrayOf(1, user.size.toByte()))
                output.write(user)
                output.write(pass.size)
                output.write(pass)
                output.flush()
                if (readU8(input) != 1 || readU8(input) != 0) throw IOException("Upstream SOCKS authentication failed")
            } else if (method != METHOD_NONE) {
                throw IOException("Upstream SOCKS requires unavailable authentication")
            }

            val bytes = address.address
            val type = if (bytes.size == 4) ATYP_IPV4 else ATYP_IPV6
            output.write(byteArrayOf(SOCKS_VERSION.toByte(), CMD_CONNECT.toByte(), 0, type.toByte()))
            output.write(bytes)
            output.write(byteArrayOf((expectedPort ushr 8).toByte(), expectedPort.toByte()))
            output.flush()

            if (readU8(input) != SOCKS_VERSION) throw IOException("Invalid upstream SOCKS response")
            val reply = readU8(input)
            readU8(input) // RSV
            when (readU8(input)) {
                ATYP_IPV4 -> readFully(input, ByteArray(4))
                ATYP_IPV6 -> readFully(input, ByteArray(16))
                ATYP_DOMAIN -> readFully(input, ByteArray(readU8(input)))
                else -> throw IOException("Invalid upstream SOCKS bound address")
            }
            readFully(input, ByteArray(2)) // bound port
            if (reply != REP_SUCCEEDED) throw IOException("Upstream SOCKS CONNECT failed: $reply")
            socket.soTimeout = 0
            return socket
        } catch (error: Exception) {
            runCatching { socket.close() }
            throw error
        }
    }

    private fun relay(client: Socket, upstream: Socket) {
        val clientToUpstream = Thread({
            runCatching { client.getInputStream().copyTo(upstream.getOutputStream()) }
            runCatching { upstream.shutdownOutput() }
        }, "stun-pinned-socks-up").apply { isDaemon = true }
        clientToUpstream.start()
        runCatching { upstream.getInputStream().copyTo(client.getOutputStream()) }
        runCatching { client.shutdownOutput() }
        runCatching { clientToUpstream.join(RELAY_JOIN_TIMEOUT_MS.toLong()) }
    }

    private fun sameHost(actual: String, expected: String): Boolean {
        fun normalized(value: String): String =
            value.trim().removePrefix("[").removeSuffix("]").trimEnd('.').lowercase()
        val actualNormalized = normalized(actual)
        val expectedNormalized = normalized(expected)
        if (actualNormalized == expectedNormalized) return true
        // Never resolve a mismatching domain here: this bridge must not perform a second DNS lookup.
        val actualIsIp = actualNormalized.contains(':') ||
            (actualNormalized.matches(Regex("[0-9.]+")) && actualNormalized.count { it == '.' } == 3)
        val expectedIsIp = expectedNormalized.contains(':') ||
            (expectedNormalized.matches(Regex("[0-9.]+")) && expectedNormalized.count { it == '.' } == 3)
        if (!actualIsIp || !expectedIsIp) return false
        // Numeric IPv6 literals may have different but equivalent textual forms.
        return runCatching {
            InetAddress.getByName(actualNormalized).address.contentEquals(
                InetAddress.getByName(expectedNormalized).address
            )
        }.getOrDefault(false)
    }

    private fun writeReply(output: java.io.OutputStream, code: Int) {
        output.write(byteArrayOf(SOCKS_VERSION.toByte(), code.toByte(), 0, ATYP_IPV4.toByte(), 0, 0, 0, 0, 0, 0))
        output.flush()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { server.close() }
        workers.shutdownNow()
    }

    companion object {
        private const val SOCKS_VERSION = 5
        private const val METHOD_NONE = 0
        private const val METHOD_USER_PASSWORD = 2
        private const val METHOD_UNAVAILABLE = 0xff
        private const val ATYP_IPV4 = 1
        private const val ATYP_DOMAIN = 3
        private const val ATYP_IPV6 = 4
        private const val CMD_CONNECT = 1
        private const val REP_SUCCEEDED = 0
        private const val REP_GENERAL_FAILURE = 1
        private const val REP_NOT_ALLOWED = 2
        private const val REP_HOST_UNREACHABLE = 4
        private const val HANDSHAKE_TIMEOUT_MS = 8_000
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val RELAY_JOIN_TIMEOUT_MS = 1_000

        fun start(
            upstreamPort: Int,
            expectedHost: String,
            expectedPort: Int,
            addresses: List<InetAddress>,
            username: String?,
            password: String?
        ): PinnedSocks5Relay {
            require(upstreamPort in 1..65535)
            require(expectedPort in 1..65535)
            require(expectedHost.isNotBlank())
            require(addresses.isNotEmpty())
            val server = ServerSocket()
            server.reuseAddress = true
            server.bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 0), 4)
            return PinnedSocks5Relay(
                server, upstreamPort, expectedHost, expectedPort, addresses.toList(), username, password
            )
        }

        private fun readU8(input: java.io.InputStream): Int {
            val value = input.read()
            if (value < 0) throw EOFException("Unexpected end of SOCKS stream")
            return value
        }

        private fun readFully(input: java.io.InputStream, target: ByteArray) {
            var offset = 0
            while (offset < target.size) {
                val count = input.read(target, offset, target.size - offset)
                if (count < 0) throw EOFException("Unexpected end of SOCKS stream")
                offset += count
            }
        }
    }
}
