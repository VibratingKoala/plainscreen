package app.plainscreen.core.parse

sealed interface ParseResult<out T> {
    data class Ok<T>(val value: T) : ParseResult<T>
    data class Partial(val reason: String) : ParseResult<Nothing>
}

data class PackageList(val valid: Set<String>, val invalid: Set<String>)

sealed interface WifiState {
    data object NoHardware : WifiState
    data class Unreadable(val reason: String) : WifiState
    data class Readable(val savers: Set<String>) : WifiState
}
