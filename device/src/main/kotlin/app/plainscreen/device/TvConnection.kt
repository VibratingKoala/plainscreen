package app.plainscreen.device

import app.plainscreen.core.Timing
import app.plainscreen.core.shell.Cmd
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.file.Path

private val IPV4 = Regex(
    "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
)

/** An IPv4 literal plus port. Hostnames are rejected so no DNS lookup can ever happen. */
data class Endpoint(val host: String, val port: Int) {
    init {
        require(IPV4.matches(host)) { "host must be an IPv4 literal" }
        require(port in 1..65535) { "port must be in 1..65535" }
    }

    fun address(): Inet4Address {
        val parts = host.split('.')
        val bytes = ByteArray(4) { parts[it].toInt().toByte() }
        return InetAddress.getByAddress(bytes) as Inet4Address
    }
}

data class ShellOutput(val exitCode: Int, val stdout: String, val stderr: String)

sealed interface CallResult<out T> {
    data class Ok<T>(val value: T) : CallResult<T>
    data class Failed(val reason: FailReason, val detail: String) : CallResult<Nothing>
}

object DeviceTiming {
    const val INSTALL_TIMEOUT_S = 180
}

interface TvConnection : AutoCloseable {
    val endpoint: Endpoint
    val isOpen: Boolean
    fun shell(cmd: Cmd, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<ShellOutput>
    fun install(apk: Path, timeoutS: Int = DeviceTiming.INSTALL_TIMEOUT_S): CallResult<Unit>

    /** Throws [IllegalArgumentException] if [pkg] is not a valid package name. */
    fun uninstall(pkg: String, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<Unit>

    /** The remote path is always `TvLog.PATH`. */
    fun writeTvLog(json: String, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<Unit>
    fun reboot(): CallResult<Unit>
}

fun interface TvConnector {
    fun connect(endpoint: Endpoint): CallResult<TvConnection>
}
