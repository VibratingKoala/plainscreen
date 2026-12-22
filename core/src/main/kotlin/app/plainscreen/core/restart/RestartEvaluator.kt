package app.plainscreen.core.restart

/** One observation of the TV's boot and Home state. */
data class Obs(
    val bootId: String?,
    val bootCompleted: Boolean,
    val homeResolved: String?,
    val homeEnabled: Boolean,
    val foregroundAfterHome: String?,
)

enum class RestartFailure { NO_REBOOT, NOT_BOOTED, UNSTABLE, HOME_CHANGED, HOME_DISABLED, HOME_BROKEN }

data class RestartVerdict(val pass: Boolean, val failures: List<RestartFailure>)

data class HoldResult(val holding: Set<String>, val wouldntStayOff: Set<String>)

/** Decides whether a TV genuinely rebooted and came back healthy. */
object RestartEvaluator {
    fun evaluate(
        before: Obs,
        after: Obs,
        afterStable: Obs,
        expectedHome: String?,
        acceptedForeground: Set<String>,
    ): RestartVerdict {
        val failures = buildList {
            if (after.bootId == null || after.bootId == before.bootId) add(RestartFailure.NO_REBOOT)
            if (!after.bootCompleted) add(RestartFailure.NOT_BOOTED)
            if (afterStable.bootId != after.bootId) add(RestartFailure.UNSTABLE)
            // An unreadable Home (before or after) fails closed: it can never count as "unchanged".
            val expected = expectedHome ?: before.homeResolved
            if (expected == null || afterStable.homeResolved == null || afterStable.homeResolved != expected) {
                add(RestartFailure.HOME_CHANGED)
            }
            if (!afterStable.homeEnabled) add(RestartFailure.HOME_DISABLED)
            if (afterStable.foregroundAfterHome !in acceptedForeground) add(RestartFailure.HOME_BROKEN)
        }
        return RestartVerdict(failures.isEmpty(), failures)
    }

    /** Check 6: reported only; an app that turned itself back on is never a restart failure. */
    fun holds(loggedOff: Set<String>, nowDisabled: Set<String>): HoldResult =
        HoldResult(loggedOff intersect nowDisabled, loggedOff - nowDisabled)
}
