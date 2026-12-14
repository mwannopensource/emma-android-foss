package com.wannlabs.emma.netguard

import java.net.InetAddress

data class ParsedDnsQuery(
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val transactionId: Int,
    val domain: String,
    val qType: Int,
    val dnsPayload: ByteArray
) {
    val srcAddress: InetAddress get() = InetAddress.getByAddress(srcIp)
    val dstAddress: InetAddress get() = InetAddress.getByAddress(dstIp)
}

/**
 * Pure binary IPv4 + UDP + DNS packet parser and response builder for Olvie NetGuard's
 * zero-TCP-overhead local DNS Watch & Block VPN mode.
 */
object DnsPacketCodec {

    private const val IP_PROTO_UDP = 17
    private const val DNS_PORT = 53

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int = packet.size): ParsedDnsQuery? {
        if (length < 28 + 12 || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8 + 12) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != IP_PROTO_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val srcPort = readU16(packet, ihl)
        val dstPort = readU16(packet, ihl + 2)
        val udpLen = readU16(packet, ihl + 4)
        if (dstPort != DNS_PORT || udpLen < 8 + 12 || ihl + udpLen > length) return null

        val dnsOffset = ihl + 8
        val dnsLen = udpLen - 8
        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLen)
        val txId = readU16(dnsPayload, 0)
        val flags = readU16(dnsPayload, 2)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null
        val qdCount = readU16(dnsPayload, 4)
        if (qdCount < 1) return null

        val (domain, qType) = parseQNameAndType(dnsPayload, 12) ?: return null
        return ParsedDnsQuery(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            transactionId = txId,
            domain = domain.lowercase(),
            qType = qType,
            dnsPayload = dnsPayload
        )
    }

    /**
     * Parses a standard uncompressed DNS QNAME starting at [startOffset] and returns `(domain, qType)`.
     */
    fun parseQNameAndType(dns: ByteArray, startOffset: Int): Pair<String, Int>? {
        if (startOffset >= dns.size) return null
        val labels = mutableListOf<String>()
        var pos = startOffset
        var safety = 0
        while (pos < dns.size && safety++ < 128) {
            val len = dns[pos].toInt() and 0xFF
            if (len == 0) {
                pos += 1
                break
            }
            // Reject pointers in QNAME of a fresh query
            if ((len and 0xC0) != 0) return null
            pos += 1
            if (pos + len > dns.size) return null
            labels.add(String(dns, pos, len, Charsets.US_ASCII))
            pos += len
        }
        if (labels.isEmpty() || pos + 4 > dns.size) return null
        val qType = readU16(dns, pos)
        return labels.joinToString(".") to qType
    }

    /**
     * Builds a standards-compliant DNS NXDOMAIN (RCODE=3) payload answering [queryPayload].
     */
    fun buildNxDomainDnsPayload(queryPayload: ByteArray): ByteArray {
        if (queryPayload.size < 12) return queryPayload
        // Find end of Question section so we echo only the clean Question back
        var pos = 12
        var safety = 0
        while (pos < queryPayload.size && safety++ < 128) {
            val len = queryPayload[pos].toInt() and 0xFF
            pos += 1
            if (len == 0) break
            pos += len
        }
        val questionEnd = (pos + 4).coerceAtMost(queryPayload.size)
        val out = queryPayload.copyOfRange(0, questionEnd)
        // Flags: QR=1 (response), RD copied from query, RA=1, RCODE=3 (NXDOMAIN)
        val reqRd = queryPayload[2].toInt() and 0x01
        out[2] = (0x80 or reqRd).toByte()
        out[3] = (0x80 or 0x03).toByte()
        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        writeU16(out, 4, 1)
        writeU16(out, 6, 0)
        writeU16(out, 8, 0)
        writeU16(out, 10, 0)
        return out
    }

    /**
     * Wraps a DNS response payload inside an IPv4 + UDP packet with valid RFC 791 IPv4 checksum
     * and UDP pseudo-header checksum.
     */
    fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        udpPayload: ByteArray
    ): ByteArray {
        val ipHeaderLen = 20
        val udpLen = 8 + udpPayload.size
        val totalLen = ipHeaderLen + udpLen
        val pkt = ByteArray(totalLen)

        // IPv4 Header
        pkt[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        pkt[1] = 0x00
        writeU16(pkt, 2, totalLen)
        writeU16(pkt, 4, 0x1A2B) // Identification
        writeU16(pkt, 6, 0x4000) // Don't Fragment
        pkt[8] = 64.toByte() // TTL
        pkt[9] = IP_PROTO_UDP.toByte()
        writeU16(pkt, 10, 0) // Checksum placeholder
        System.arraycopy(srcIp, 0, pkt, 12, 4)
        System.arraycopy(dstIp, 0, pkt, 16, 4)
        val ipChecksum = computeChecksum(pkt, 0, ipHeaderLen)
        writeU16(pkt, 10, ipChecksum)

        // UDP Header
        writeU16(pkt, ipHeaderLen, srcPort)
        writeU16(pkt, ipHeaderLen + 2, dstPort)
        writeU16(pkt, ipHeaderLen + 4, udpLen)
        writeU16(pkt, ipHeaderLen + 6, 0) // Checksum placeholder
        System.arraycopy(udpPayload, 0, pkt, ipHeaderLen + 8, udpPayload.size)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, pkt, ipHeaderLen, udpLen)
        writeU16(pkt, ipHeaderLen + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)
        return pkt
    }

    private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        pkt: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0L
        // IPv4 pseudo-header
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += IP_PROTO_UDP
        sum += udpLen

        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            sum += ((pkt[i].toInt() and 0xFF) shl 8) or (pkt[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (pkt[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun readU16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun writeU16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }
}
