package app.plainscreen.device

/**
 * Why a device operation failed. Meanings:
 *
 * - [TIMEOUT]: the TV didn't answer in time. On first connect over 5555 it's usually the
 *   "Allow debugging?" prompt waiting on the TV.
 * - [DISCONNECTED]: the session dropped.
 * - [CLOSED]: the connection was already closed.
 * - [REFUSED]: nothing is listening (debugging off).
 * - [NO_ROUTE]: the address is unreachable.
 * - [LOCAL_NETWORK_BLOCKED]: macOS Local Network permission.
 * - [AUTH_REJECTED]: the TV doesn't trust this computer's key (TLS).
 * - [PAIRING_FAILED]: wrong or expired code, or the pairing exchange failed.
 * - [INSTALL_REFUSED]: Android refused the APK; detail is the `INSTALL_FAILED_...` token.
 * - [KEY_CORRUPT] / [KEY_UNREADABLE]: a problem with the local key file.
 * - [OTHER]: anything else.
 */
enum class FailReason {
    TIMEOUT, DISCONNECTED, CLOSED, REFUSED, NO_ROUTE, LOCAL_NETWORK_BLOCKED, AUTH_REJECTED,
    PAIRING_FAILED, INSTALL_REFUSED, KEY_CORRUPT, KEY_UNREADABLE, OTHER
}
