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
        for (h in listOf("evil.example", "::1", "256.1.1.1", "1.2.3", "01.2.3.4", "1.2.3.4.5", "1.2.3.4\n")) {
            assertFailsWith<IllegalArgumentException>(h) { Endpoint(h, 5555) }
        }
    }

    @Test
    fun addressDoesNoDnsLookup() {
        val a = Endpoint("192.168.0.117", 5555).address()
        assertContentEquals(byteArrayOf(192.toByte(), 168.toByte(), 0, 117), a.address)
    }

    @Test
    fun endpointAcceptsBoundaries() {
        Endpoint("0.0.0.0", 1)
        Endpoint("255.255.255.255", 65535)
    }
}
