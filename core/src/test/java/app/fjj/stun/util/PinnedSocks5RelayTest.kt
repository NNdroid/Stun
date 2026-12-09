package app.fjj.stun.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PinnedSocks5RelayTest {

    @Test
    fun forwardsValidatedNumericAddressWhileKeepingDomainAtLocalSocksBoundary() {
        val upstream = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val observedAddress = AtomicReference<ByteArray>()
        val upstreamDone = CountDownLatch(1)
        val upstreamFailure = AtomicReference<Throwable?>()
        val upstreamThread = Thread {
            try {
                upstream.accept().use { socket ->
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()
                    assertEquals(5, input.read())
                    assertEquals(1, input.read())
                    assertEquals(2, input.read())
                    output.write(byteArrayOf(5, 2))
                    output.flush()
                    assertEquals(1, input.read()) // RFC 1929
                    val userLength = input.read()
                    val user = ByteArray(userLength).also { readFully(input, it) }.toString(Charsets.UTF_8)
                    val passLength = input.read()
                    val pass = ByteArray(passLength).also { readFully(input, it) }.toString(Charsets.UTF_8)
                    assertEquals("relay-user", user)
                    assertEquals("relay-password", pass)
                    output.write(byteArrayOf(1, 0))
                    output.flush()

                    assertEquals(5, input.read())
                    assertEquals(1, input.read())
                    assertEquals(0, input.read())
                    assertEquals(1, input.read()) // IPv4, not a domain name.
                    observedAddress.set(ByteArray(4).also { readFully(input, it) })
                    assertEquals(1, input.read())
                    assertEquals(187, input.read()) // 443
                    output.write(byteArrayOf(5, 0, 0, 1, 127, 0, 0, 1, 0, 0))
                    output.write(0x42)
                    output.flush()
                }
            } catch (error: Throwable) {
                upstreamFailure.set(error)
            } finally {
                upstreamDone.countDown()
            }
        }.apply { isDaemon = true; start() }

        val pinned = InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))
        PinnedSocks5Relay.start(
            upstreamPort = upstream.localPort,
            expectedHost = "cdn.example.com",
            expectedPort = 443,
            addresses = listOf(pinned),
            username = "relay-user",
            password = "relay-password"
        ).use { relay ->
            Socket(
                Proxy(
                    Proxy.Type.SOCKS,
                    InetSocketAddress(InetAddress.getByName("127.0.0.1"), relay.port)
                )
            ).use { client ->
                client.connect(InetSocketAddress.createUnresolved("cdn.example.com", 443), 3_000)
                assertEquals(0x42, client.getInputStream().read())
            }
        }

        assertTrue("upstream SOCKS exchange did not finish", upstreamDone.await(3, TimeUnit.SECONDS))
        upstream.close()
        upstreamFailure.get()?.let { throw AssertionError("upstream SOCKS exchange failed", it) }
        assertTrue(observedAddress.get()!!.contentEquals(byteArrayOf(8, 8, 8, 8)))
        upstreamThread.join(1_000)
        assertFalse(upstreamThread.isAlive)
    }

    @Test
    fun rejectsA differentOriginBeforeOpeningUpstreamConnection() {
        val upstream = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply {
            soTimeout = 300
        }
        try {
            PinnedSocks5Relay.start(
                upstreamPort = upstream.localPort,
                expectedHost = "cdn.example.com",
                expectedPort = 443,
                addresses = listOf(InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))),
                username = null,
                password = null
            ).use { relay ->
                Socket(
                    Proxy(
                        Proxy.Type.SOCKS,
                        InetSocketAddress(InetAddress.getByName("127.0.0.1"), relay.port)
                    )
                ).use { client ->
                    client.soTimeout = 2_000
                    val rejected = runCatching {
                        client.connect(InetSocketAddress.createUnresolved("attacker.example", 443), 2_000)
                    }.isFailure
                    assertTrue("unexpected SOCKS origin must be rejected", rejected)
                }
            }
            assertTrue(
                "the bridge must reject an unexpected origin before contacting upstream",
                runCatching { upstream.accept() }.isFailure
            )
        } finally {
            upstream.close()
        }
    }

    private fun readFully(input: java.io.InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count < 0) throw java.io.EOFException()
            offset += count
        }
    }
}
