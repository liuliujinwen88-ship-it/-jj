package com.jjchess.assistant

import com.jjchess.assistant.library.buildCloudQueryUrl
import com.jjchess.assistant.library.buildCloudCatalogUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class CloudGameClientTest {
    @Test
    fun appendsEncodedFenToCloudEndpoint() {
        val url = buildCloudQueryUrl("https://example.org/api/games", "rnbakabnr/9 w")

        assertEquals(
            "fen=rnbakabnr/9 w",
            URLDecoder.decode(url.substringAfter('?'), StandardCharsets.UTF_8.name())
        )
    }

    @Test
    fun keepsExistingQueryParameters() {
        val url = buildCloudQueryUrl("https://example.org/api?format=json", "fen")

        assertEquals("format=json&fen=fen", url.substringAfter('?'))
    }

    @Test
    fun refusesInsecureCloudEndpoints() {
        assertThrows(IllegalArgumentException::class.java) {
            buildCloudQueryUrl("http://example.org/api", "fen")
        }
    }

    @Test
    fun catalogDownloadUsesHttpsEndpointWithoutQuery() {
        assertEquals(
            "https://example.org/games.json",
            buildCloudCatalogUrl("https://example.org/games.json")
        )
        assertThrows(IllegalArgumentException::class.java) {
            buildCloudCatalogUrl("https://example.org/games.json?token=value")
        }
    }
}
