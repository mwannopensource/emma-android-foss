package com.wannlabs.emma.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RemotePairingQrParserTest {

    @Test
    fun parse_compactEmmaDeepLinkWithTunnelAndLanFallback() {
        val raw = "emma://pair?v=1&c=166894&u=https%3A%2F%2Fdemo-tunnel.trycloudflare.com&l=http%3A%2F%2F192.168.1.50%3A4747&n=Demo-Workstation.local"
        val parsed = RemotePairingQrParser.parse(raw)

        assertNotNull(parsed)
        assertEquals("166894", parsed!!.code)
        assertEquals(
            listOf(
                "https://demo-tunnel.trycloudflare.com",
                "http://192.168.1.50:4747"
            ),
            parsed.candidateUrls
        )
        assertEquals("Demo-Workstation", parsed.machineName)
    }

    @Test
    fun parse_supportsLongParameterAliasesAndDeduplicatesUrls() {
        val raw = "emma://pair?code=482910&url=http%3A%2F%2F10.0.0.15%3A4747%2F&lan=http%3A%2F%2F10.0.0.15%3A4747&name=Studio+Mac"
        val parsed = RemotePairingQrParser.parse(raw)

        assertNotNull(parsed)
        assertEquals("482910", parsed!!.code)
        assertEquals(listOf("http://10.0.0.15:4747"), parsed.candidateUrls)
        assertEquals("Studio Mac", parsed.machineName)
    }

    @Test
    fun parse_supportsJsonFallbackPayload() {
        val raw = """{"code":"908172","url":"https://mac.trycloudflare.com/","lan":"http://192.168.1.20:4747","name":"Desk-Mac"}"""
        val parsed = RemotePairingQrParser.parse(raw)

        assertNotNull(parsed)
        assertEquals("908172", parsed!!.code)
        assertEquals(
            listOf("https://mac.trycloudflare.com", "http://192.168.1.20:4747"),
            parsed.candidateUrls
        )
        assertEquals("Desk-Mac", parsed.machineName)
    }

    @Test
    fun parse_rejectsNonEmmaUnsafeOrIncompletePayloads() {
        assertNull(RemotePairingQrParser.parse(""))
        assertNull(RemotePairingQrParser.parse("https://wannlabs.com"))
        assertNull(RemotePairingQrParser.parse("WIFI:T:WPA;S:Home;P:secret;;"))
        assertNull(RemotePairingQrParser.parse("emma://live"))
        assertNull(RemotePairingQrParser.parse("emma://pair?v=1&c=123&u=https%3A%2F%2Fmac.trycloudflare.com"))
        assertNull(RemotePairingQrParser.parse("emma://pair?v=1&c=166894&u=javascript%3Aalert(1)"))
        assertNull(RemotePairingQrParser.parse("emma://pair?v=1&c=166894&u=http%3A%2F%2F127.0.0.1%3A4747"))
        assertNull(RemotePairingQrParser.parse("emma://pair?v=1&c=166894&u=http%3A%2F%2F169.254.1.5%3A4747"))
    }
}
