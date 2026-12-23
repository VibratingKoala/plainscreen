package app.plainscreen.device.net

import app.plainscreen.device.FailReason
import com.flyfishxu.kadb.exception.AdbPairAuthException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.SocketException
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedChannelException
import java.nio.channels.InterruptedByTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetErrorsTest {
    private fun ip(s: String) = InetAddress.getByAddress(s.split('.').map { it.toInt().toByte() }.toByteArray()) as Inet4Address
    private val subnet = LocalSubnet(ip("192.168.0.144"), 24)
    private val tv = ip("192.168.0.117")
    private val mac26 = HostOs("Mac OS X", 26)

    private fun c(t: Throwable, target: Inet4Address? = tv, os: HostOs = mac26, subnets: List<LocalSubnet> = listOf(subnet)) =
        NetErrors.classify(t, target, os, subnets)

    @Test fun macos15SubnetNoRouteIsLocalNetworkBlocked() =
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(NoRouteToHostException()))

    @Test fun macos14IsPlainNoRoute() =
        assertEquals(FailReason.NO_ROUTE, c(NoRouteToHostException(), os = HostOs("Mac OS X", 14)))

    @Test fun offSubnetIsPlainNoRoute() =
        assertEquals(FailReason.NO_ROUTE, c(NoRouteToHostException(), target = ip("10.0.0.5")))

    @Test fun linuxIsPlainNoRoute() =
        assertEquals(FailReason.NO_ROUTE, c(NoRouteToHostException(), os = HostOs("Linux", 6)))

    @Test fun nullTargetIsPlainNoRoute() =
        assertEquals(FailReason.NO_ROUTE, c(NoRouteToHostException(), target = null))

    @Test fun unknownVersionIsPlainNoRoute() =
        assertEquals(FailReason.NO_ROUTE, c(NoRouteToHostException(), os = HostOs("Mac OS X", null)))

    @Test fun ehostunreachMessageRecognised() =
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(SocketException("connect failed: EHOSTUNREACH")))

    @Test fun connectExceptionRefusedVsTimedOut() {
        assertEquals(FailReason.REFUSED, c(ConnectException("Connection refused")))
        assertEquals(FailReason.TIMEOUT, c(ConnectException("Operation timed out")))
        assertEquals(FailReason.NO_ROUTE, c(ConnectException("x")))
    }

    @Test fun dropExceptionsAreDisconnected() {
        assertEquals(FailReason.DISCONNECTED, c(EOFException()))
        assertEquals(FailReason.DISCONNECTED, c(ClosedChannelException()))
        assertEquals(FailReason.DISCONNECTED, c(AsynchronousCloseException()))
        assertEquals(FailReason.DISCONNECTED, c(IOException("Connection reset by peer")))
        assertEquals(FailReason.DISCONNECTED, c(IOException("Broken pipe")))
    }

    @Test fun nioTimeoutIsTimeout() =
        assertEquals(FailReason.TIMEOUT, c(InterruptedByTimeoutException()))

    @Test fun pairAuthIsAuthRejected() =
        assertEquals(FailReason.AUTH_REJECTED, c(AdbPairAuthException()))

    @Test fun causeChainWalked() =
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(RuntimeException(NoRouteToHostException())))

    @Test fun unknownIsOther() = assertEquals(FailReason.OTHER, c(IllegalStateException("boom")))

    @Test fun inSubnetBoundaries() {
        assertTrue(NetErrors.inSubnet(ip("192.168.0.0"), subnet))
        assertTrue(NetErrors.inSubnet(ip("192.168.0.255"), subnet))
        assertFalse(NetErrors.inSubnet(ip("192.168.1.0"), subnet))
        val host = LocalSubnet(ip("192.168.0.9"), 32)
        assertTrue(NetErrors.inSubnet(ip("192.168.0.9"), host))
        assertFalse(NetErrors.inSubnet(ip("192.168.0.10"), host))
    }

    @Test fun currentOsVersionParsing() {
        assertEquals(26, NetErrors.parseMajor("26.5.2"))
        assertEquals(10, NetErrors.parseMajor("10.0"))
        assertNull(NetErrors.parseMajor("abc"))
    }

    @Test fun causeCycleTerminatesAsOther() {
        val a = RuntimeException("a"); val b = RuntimeException("b")
        a.initCause(b); b.initCause(a)
        assertEquals(FailReason.OTHER, c(a))
    }

    @Test fun outermostWinsOverCause() {
        assertEquals(FailReason.DISCONNECTED, c(IOException("closed", NoRouteToHostException())))
        assertEquals(FailReason.TIMEOUT, c(SocketTimeoutException().apply { initCause(NoRouteToHostException()) }))
        // AdbPairAuthException is final with no message constructor; its outer position still beats a "closed" cause.
        assertEquals(FailReason.AUTH_REJECTED, c(AdbPairAuthException().apply { initCause(IOException("closed")) }))
    }

    @Test fun connectExceptionNoRouteMessageIsNoRouteRule() {
        assertEquals(FailReason.NO_ROUTE, c(ConnectException("No route to host"), os = HostOs("Linux", 6)))
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(ConnectException("No route to host")))
    }

    @Test fun plainIoExceptionNoRouteMessage() =
        assertEquals(FailReason.NO_ROUTE, c(IOException("No route to host"), os = HostOs("Linux", 6)))

    @Test fun socketTimeoutIsTimeout() = assertEquals(FailReason.TIMEOUT, c(SocketTimeoutException()))

    @Test fun macVersionAndNameBoundaries() {
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(NoRouteToHostException(), os = HostOs("Mac OS X", 15)))
        assertEquals(FailReason.LOCAL_NETWORK_BLOCKED, c(NoRouteToHostException(), os = HostOs("mac os x", 26)))
    }

    @Test fun inSubnetPrefixZeroAndNeighbour() {
        assertTrue(NetErrors.inSubnet(ip("8.8.8.8"), LocalSubnet(ip("192.168.0.1"), 0)))
        assertFalse(NetErrors.inSubnet(ip("192.167.255.255"), LocalSubnet(ip("192.168.0.0"), 24)))
    }

    @Test fun refusedIsCaseInsensitive() =
        assertEquals(FailReason.REFUSED, c(ConnectException("Connection REFUSED")))
}
