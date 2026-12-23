package app.plainscreen.device.net

import app.plainscreen.device.FailReason
import com.flyfishxu.kadb.exception.AdbPairAuthException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedChannelException
import java.nio.channels.InterruptedByTimeoutException

data class HostOs(val name: String, val majorVersion: Int?) {
    val isMac: Boolean get() = name.startsWith("Mac", ignoreCase = true)
    val isWindows: Boolean get() = name.startsWith("Windows", ignoreCase = true)
}

data class LocalSubnet(val address: Inet4Address, val prefixLength: Int)

/** Pure classification of network exceptions into [FailReason]. No probes, no DNS. */
object NetErrors {
    fun classify(t: Throwable, target: Inet4Address?, os: HostOs, subnets: List<LocalSubnet>): FailReason {
        val seen = HashSet<Throwable>()
        var cur: Throwable? = t
        while (cur != null && seen.add(cur)) {
            classifyOne(cur, target, os, subnets)?.let { return it }
            cur = cur.cause
        }
        return FailReason.OTHER
    }

    private fun classifyOne(
        t: Throwable, target: Inet4Address?, os: HostOs, subnets: List<LocalSubnet>,
    ): FailReason? {
        val msg = t.message.orEmpty()
        if (t is InterruptedByTimeoutException || t is SocketTimeoutException) return FailReason.TIMEOUT
        if (t is AdbPairAuthException) return FailReason.AUTH_REJECTED
        if (isNoRoute(t, msg)) {
            val blocked = os.isMac && (os.majorVersion ?: 0) >= 15 && target != null &&
                subnets.any { inSubnet(target, it) }
            return if (blocked) FailReason.LOCAL_NETWORK_BLOCKED else FailReason.NO_ROUTE
        }
        if (t is ConnectException) {
            return when {
                msg.contains("refused", ignoreCase = true) -> FailReason.REFUSED
                msg.contains("timed out", ignoreCase = true) -> FailReason.TIMEOUT
                else -> FailReason.NO_ROUTE
            }
        }
        if (t is EOFException || t is ClosedChannelException || t is AsynchronousCloseException) {
            return FailReason.DISCONNECTED
        }
        if (t is IOException && listOf("reset", "broken pipe", "closed").any { msg.contains(it, ignoreCase = true) }) {
            return FailReason.DISCONNECTED
        }
        return null
    }

    private fun isNoRoute(t: Throwable, msg: String): Boolean =
        t is NoRouteToHostException ||
            ((t is ConnectException || t is SocketException || t is IOException) &&
                (msg.contains("No route to host") || msg.contains("EHOSTUNREACH")))

    fun currentOs(): HostOs =
        HostOs(System.getProperty("os.name").orEmpty(), parseMajor(System.getProperty("os.version").orEmpty()))

    internal fun parseMajor(version: String): Int? =
        Regex("^\\s*(\\d+)").find(version)?.groupValues?.get(1)?.toIntOrNull()

    fun localSubnets(): List<LocalSubnet> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { ia ->
                (ia.address as? Inet4Address)?.let { LocalSubnet(it, ia.networkPrefixLength.toInt()) }
            }
    } catch (_: SocketException) {
        emptyList()
    }

    fun inSubnet(addr: Inet4Address, s: LocalSubnet): Boolean {
        if (s.prefixLength !in 0..32) return false
        val mask = if (s.prefixLength == 0) 0 else (-1 shl (32 - s.prefixLength))
        return (toInt(addr) and mask) == (toInt(s.address) and mask)
    }

    private fun toInt(a: Inet4Address): Int =
        a.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
}
