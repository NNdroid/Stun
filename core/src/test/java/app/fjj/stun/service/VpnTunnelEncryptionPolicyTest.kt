package app.fjj.stun.service

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the encryption layer that protects VPN payloads independently of optional outer TLS. */
class VpnTunnelEncryptionPolicyTest {
    private fun source(relative: String): String {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(7) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile ?: return@repeat
        }
        error("missing source file: $relative")
    }

    @Test
    fun everyTunnelTransportFlowsThroughTheCommonEncryptedSshSession() {
        val dialer = source("core/jni/myssh/dialer.go")
        assertTrue("DialNode must establish the transport before SSH",
            dialer.contains("conn, err := dialTunnel(ctx, cfg)"))
        assertTrue("every transport must then be wrapped by dialSSH",
            dialer.contains("client, err := dialSSH(ctx, conn, cfg, isPing)"))

        val sshClient = source("core/jni/myssh/ssh_client.go")
        assertTrue("SSH handshake must run over the transport connection",
            sshClient.contains("ssh.NewClientConn(conn, cfg.SshAddr, sshConfig)"))
        val cipherBlock = Regex("Ciphers:\\s*\\[\\]string\\s*\\{([\\s\\S]*?)\\}")
            .find(sshClient)?.groupValues?.get(1)
            ?: throw AssertionError("SSH cipher allowlist is missing")
        val ciphers = Regex("\\\"([^\\\"]+)\\\"")
            .findAll(cipherBlock).map { it.groupValues[1] }.toList()
        assertEquals(
            "SSH must retain only authenticated modern ciphers",
            listOf("aes128-gcm@openssh.com", "chacha20-poly1305@openssh.com", "aes256-gcm@openssh.com"),
            ciphers
        )
    }

    @Test
    fun xhttpHttpOnlyTransportStillFeedsTheEncryptedSshLayer() {
        val xhttp = source("core/jni/myssh/tunnel_xhttp.go")
        assertTrue(xhttp.contains("client.DialContext(ctx, \"tcp\", cfg.SshAddr)"))
        val dialer = source("core/jni/myssh/dialer.go")
        assertTrue(dialer.contains("client, err := dialSSH(ctx, conn, cfg, isPing)"))
    }
}
