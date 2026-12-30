package com.abasing.airslice.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * /api/server-info body regression tests. The response is consumed by the
 * desktop app (serde deserializes it on connect) and by the guest web UI
 * (app.js fetches it at bootstrap and polls it for live upload state), so a
 * malformed body breaks every client at once: a Live Camera development
 * build shipped a hand-rolled template with a stray quote after the
 * uploadTrusted boolean — "…"uploadTrusted":true","platform":… — and the
 * desktop failed with "Bad server response: Failed to read JSON: expected
 * `,` or `}` at line 1 column 173" while the guest web UI stayed blank.
 *
 * These tests pin the response shape so a quoting bug can never ship again.
 */
class ServerInfoJsonTest {

    private fun build(
        connectionMode: String = "WIFI",
        deviceName: String = "Galaxy S22 Ultra",
        requirePin: Boolean = true,
        authenticated: Boolean = false,
        language: String = "en",
        isRtl: Boolean = false,
        uploadAllowed: Boolean = true,
        uploadTrusted: Boolean = false
    ): String = LocalServerEngine.serverInfoJson(
        connectionMode = connectionMode,
        deviceName = deviceName,
        requirePin = requirePin,
        authenticated = authenticated,
        language = language,
        isRtl = isRtl,
        uploadAllowed = uploadAllowed,
        uploadTrusted = uploadTrusted
    ).toString()

    @Test
    fun `body is strictly valid JSON and parses back with every field`() {
        val parsed = JSONObject(build())
        assertEquals("WIFI", parsed.getString("connectionMode"))
        assertEquals("Galaxy S22 Ultra", parsed.getString("deviceName"))
        assertEquals("en", parsed.getString("language"))
        assertEquals("android", parsed.getString("platform"))
    }

    @Test
    fun `booleans are JSON booleans, not quoted strings`() {
        val parsed = JSONObject(build())
        for (field in listOf("requirePin", "authenticated", "isRtl", "uploadAllowed", "uploadTrusted")) {
            assertTrue("$field must serialize as a JSON boolean", parsed.get(field) is Boolean)
        }
        assertTrue(parsed.getBoolean("requirePin"))
        assertFalse(parsed.getBoolean("authenticated"))
        assertFalse(parsed.getBoolean("isRtl"))
        assertTrue(parsed.getBoolean("uploadAllowed"))
        assertFalse(parsed.getBoolean("uploadTrusted"))
    }

    @Test
    fun `values with JSON metacharacters stay escaped and round-trip`() {
        val hostileName = "Model \"Pro\" } , { :"
        val body = build(deviceName = hostileName, connectionMode = "HOTSPOT", language = "ar", isRtl = true)
        val parsed = JSONObject(body)
        assertEquals(hostileName, parsed.getString("deviceName"))
        assertEquals("HOTSPOT", parsed.getString("connectionMode"))
        assertEquals("ar", parsed.getString("language"))
        assertTrue(parsed.getBoolean("isRtl"))
    }

    @Test
    fun `body matches the desktop contract field set`() {
        val parsed = JSONObject(build())
        // The desktop's ServerInfo struct and the guest web UI's bootstrap
        // both read these exact keys; none may be missing or renamed.
        for (key in listOf(
            "connectionMode", "deviceName", "requirePin", "authenticated",
            "language", "isRtl", "uploadAllowed", "uploadTrusted", "platform"
        )) {
            assertTrue("missing key \"$key\" in $parsed", parsed.has(key))
        }
    }
}
