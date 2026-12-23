package app.plainscreen.device

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class EndpointTest {
    @Test
    fun endpointRejectsBadPort() {
        assertFailsWith<IllegalArgumentException> { Endpoint("192.168.0.117", 0) }
        assertFailsWith<IllegalArgumentException> { Endpoint("192.168.0.117", 70000) }
    }

    @Test
    fun endpointRejectsHostname() {
        for (h in listOf("evil.example", "::1", "256.1.1.1", "1.2.3")) {
            assertFailsWith<IllegalArgumentException>(h) { Endpoint(h, 5555) }
        }
    }

    @Test
    fun addressDoesNoDnsLookup() {
        val a = Endpoint("192.168.0.117", 5555).address()
        assertContentEquals(byteArrayOf(192.toByte(), 168.toByte(), 0, 117), a.address)
    }
}
