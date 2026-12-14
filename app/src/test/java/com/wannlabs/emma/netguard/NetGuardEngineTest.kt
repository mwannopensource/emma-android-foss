package com.wannlabs.emma.netguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class NetGuardEngineTest {

    @Test
    fun parsesIpv4UdpDnsQueryAndBuildsValidNxDomainResponsePacket() {
        val dnsQuery = buildTestDnsQuery(txId = 0x4A2F, domain = "api.mixpanel.com")
        val srcIp = byteArrayOf(10, 111, 222.toByte(), 1)
        val dstIp = byteArrayOf(10, 111, 222.toByte(), 2)
        val ipPacket = DnsPacketCodec.buildIpv4UdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 54321,
            dstPort = 53,
            udpPayload = dnsQuery
        )

        val parsed = DnsPacketCodec.parseIpv4UdpDnsQuery(ipPacket, ipPacket.size)
        assertNotNull(parsed)
        assertEquals(0x4A2F, parsed!!.transactionId)
        assertEquals("api.mixpanel.com", parsed.domain)
        assertEquals(1, parsed.qType) // A record
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)

        val nxPayload = DnsPacketCodec.buildNxDomainDnsPayload(parsed.dnsPayload)
        // QR bit = 1, RCODE = 3 (NXDOMAIN)
        assertEquals(0x80, nxPayload[2].toInt() and 0x80)
        assertEquals(0x03, nxPayload[3].toInt() and 0x0F)
        // Transaction ID preserved
        assertEquals(0x4A, nxPayload[0].toInt() and 0xFF)
        assertEquals(0x2F, nxPayload[1].toInt() and 0xFF)

        val responsePkt = DnsPacketCodec.buildIpv4UdpPacket(
            srcIp = parsed.dstIp,
            dstIp = parsed.srcIp,
            srcPort = parsed.dstPort,
            dstPort = parsed.srcPort,
            udpPayload = nxPayload
        )
        assertTrue(responsePkt.size >= 28 + nxPayload.size)
        // Verify swapped source/dest ports
        assertEquals(53, ((responsePkt[20].toInt() and 0xFF) shl 8) or (responsePkt[21].toInt() and 0xFF))
        assertEquals(54321, ((responsePkt[22].toInt() and 0xFF) shl 8) or (responsePkt[23].toInt() and 0xFF))
    }

    @Test
    fun evaluatesBlockedAppsTrackersCustomRulesAndAllowOverrides() {
        val cfg = NetGuardConfig(
            mode = NetGuardMode.DNS_WATCH_BLOCK,
            blockTrackers = true,
            blockedPackages = setOf("com.noisy.app"),
            blockedDomains = listOf("ads.custom.example"),
            allowedDomains = listOf("allowed.mixpanel.com", "api.mixpanel.com")
        )

        val appBlocked = NetGuardPolicy.evaluateDnsQuery("example.com", "com.noisy.app", cfg)
        assertTrue(appBlocked.blocked)
        assertTrue(appBlocked.reason.contains("com.noisy.app"))

        val trackerBlocked = NetGuardPolicy.evaluateDnsQuery("www.google-analytics.com", "com.other.app", cfg)
        assertTrue(trackerBlocked.blocked)

        val customBlocked = NetGuardPolicy.evaluateDnsQuery("sub.ads.custom.example", "com.other.app", cfg)
        assertTrue(customBlocked.blocked)

        val allowOverride = NetGuardPolicy.evaluateDnsQuery("api.mixpanel.com", "com.other.app", cfg)
        assertFalse(allowOverride.blocked)

        val normalAllowed = NetGuardPolicy.evaluateDnsQuery("tailscale.com", "com.tailscale.ipn", cfg)
        assertFalse(normalAllowed.blocked)
    }

    @Test
    fun formatsTrafficBytesHumanReadably() {
        assertEquals("512 B", NetGuardPolicy.formatBytes(512L))
        assertEquals("2.0 KB", NetGuardPolicy.formatBytes(2048L))
        assertEquals("1.5 MB", NetGuardPolicy.formatBytes(1_572_864L))
        assertEquals("1.00 GB", NetGuardPolicy.formatBytes(1_073_741_824L))
    }

    private fun buildTestDnsQuery(txId: Int, domain: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((txId ushr 8) and 0xFF)
        out.write(txId and 0xFF)
        // Standard query with RD=1
        out.write(0x01); out.write(0x00)
        // QDCOUNT=1, AN/NS/AR=0
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        domain.split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00)
        // QTYPE = A (1), QCLASS = IN (1)
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x01)
        return out.toByteArray()
    }
}
