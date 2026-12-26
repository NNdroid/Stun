package app.fjj.stun.ui

import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import app.fjj.stun.service.VpnConfigBuilder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FieldRulesEcmpTest {

    @Test
    fun `ecmpRace spec matches TCP tunnel families`() {
        for (type in listOf(
            Profile.TUNNEL_TYPE_RAW,
            Profile.TUNNEL_TYPE_WEBSOCKET,
            Profile.TUNNEL_TYPE_HTTP,
            Profile.TUNNEL_TYPE_H2,
            Profile.TUNNEL_TYPE_GRPC,
            Profile.TUNNEL_TYPE_XHTTP,
        )) {
            assertTrue("Expected $type to enable ecmpRace", TunnelFieldSpecs.forType(type).ecmpRace)
        }
        for (type in listOf(
            Profile.TUNNEL_TYPE_H3,
            Profile.TUNNEL_TYPE_WEBTRANSPORT,
            Profile.TUNNEL_TYPE_MASQUE,
            Profile.TUNNEL_TYPE_QUIC,
            Profile.TUNNEL_TYPE_KCP,
            Profile.TUNNEL_TYPE_UDP_CUSTOM,
            Profile.TUNNEL_TYPE_DNS,
            Profile.TUNNEL_TYPE_ICMP_CUSTOM,
        )) {
            assertFalse("Expected $type not to enable ecmpRace", TunnelFieldSpecs.forType(type).ecmpRace)
        }
    }

    @Test
    fun `fieldRules validates ecmpRaceCount only on TCP tunnels`() {
        for (valid in listOf("", "0", "1", "2", "8", "16")) {
            val verdict = FieldRules.compute(
                baseInputs(TunnelFieldSpecs.forType(Profile.TUNNEL_TYPE_RAW)).copy(ecmpRaceCount = valid)
            )
            assertNull("Expected valid '$valid'", verdict.errors[FieldKey.ECMP_RACE_COUNT])
        }

        for (invalid in listOf("-1", "17", "99", "abc")) {
            val verdict = FieldRules.compute(
                baseInputs(TunnelFieldSpecs.forType(Profile.TUNNEL_TYPE_RAW)).copy(ecmpRaceCount = invalid)
            )
            assertEquals(CoreR.string.error_ecmp_race_count, verdict.errors[FieldKey.ECMP_RACE_COUNT])
        }

        val quicVerdict = FieldRules.compute(
            baseInputs(TunnelFieldSpecs.forType(Profile.TUNNEL_TYPE_QUIC)).copy(ecmpRaceCount = "99")
        )
        assertNull(quicVerdict.errors[FieldKey.ECMP_RACE_COUNT])
    }

    @Test
    fun `vpnConfigBuilder emits ecmp_race_count for TCP tunnels and omits for UDP tunnels`() {
        val ctx = RuntimeEnvironment.getApplication()
        val tcpProfile = Profile(
            id = "tcp-ecmp",
            sshAddr = "1.2.3.4:22",
            tunnelType = Profile.TUNNEL_TYPE_RAW,
            ecmpRaceCount = 4,
        )
        val tcpJson = JSONObject(VpnConfigBuilder.buildMySshConfig(ctx, tcpProfile))
        assertEquals(4, tcpJson.getInt("ecmp_race_count"))

        val clamped = tcpProfile.copy(ecmpRaceCount = 99)
        val clampedJson = JSONObject(VpnConfigBuilder.buildMySshConfig(ctx, clamped))
        assertEquals(16, clampedJson.getInt("ecmp_race_count"))

        val quicProfile = Profile(
            id = "quic-no-ecmp",
            sshAddr = "1.2.3.4:22",
            proxyAddr = "1.2.3.4:443",
            tunnelType = Profile.TUNNEL_TYPE_QUIC,
            ecmpRaceCount = 4,
        )
        val quicJson = JSONObject(VpnConfigBuilder.buildMySshConfig(ctx, quicProfile))
        assertFalse(quicJson.has("ecmp_race_count"))
    }

    private fun baseInputs(spec: TunnelFieldSpec) = FieldInputs(
        spec = spec,
        tlsActive = false,
        sshAddr = "127.0.0.1:22",
        proxyAddr = "example.com:443",
        serverName = "",
        customPath = "",
        customPathVisible = false,
        dnsServers = "",
        dnsDomain = "",
        dnsRecordType = "",
        dnsPsk = "",
        dnsMarker = "",
        noisePublicKey = "",
        udpPsk = "",
        udpMagic = "",
        udpMaxPkt = "",
        udpMtuProbe = "",
        icmpPsk = "",
        icmpMagic = "",
        kcpPassword = "",
        kcpSndwnd = "",
        kcpRcvwnd = "",
        kcpMtu = "",
        kcpSmuxver = "",
        kcpKeepalive = "",
        kcpDataShards = "",
        kcpParityShards = "",
        httpPayload = "",
        authEnabled = true,
        authUser = "",
        authPass = "",
        authToken = "psk-token",
        verifySshFp = false,
        sshFingerprint = "",
        verifyCertFp = false,
        certFingerprint = "",
        chunkSize = "",
        heartbeat = "",
        paddingMinBytes = "",
        masqueAlpn = "",
        xhttpPadding = "",
        xhttpWindowSizeMB = "",
        xhttpMaxConns = "",
        sshPassFallbackAvailable = true,
    )
}
