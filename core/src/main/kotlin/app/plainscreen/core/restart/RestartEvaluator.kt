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

/**
 * Check 6 outcome. [holding]: still off. [wouldntStayOff]: positively seen enabled again. [unknown]: seen in
 * neither list (a failed or empty read); their records are kept and they are never reported as back on.
 */
data class HoldResult(val holding: Set<String>, val wouldntStayOff: Set<String>, val unknown: Set<String>)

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

    /**
     * Check 6: reported only; an app that turned itself back on is never a restart failure.
     *
     * [nowDisabled] is the disabled list; [nowEnabled] is the full package list (read with requireMarker=true)
     * minus the disabled list. An app counts as "wouldn't stay off" only when positively seen enabled; one seen
     * in neither set is [HoldResult.unknown]. Fail closed: if either read is Partial or not trustworthy, the
     * caller must pass empty sets for both, so every logged app lands in unknown.
     */
    fun holds(loggedOff: Set<String>, nowDisabled: Set<String>, nowEnabled: Set<String>): HoldResult {
        val holding = loggedOff intersect nowDisabled
        val backOn = (loggedOff - nowDisabled) intersect nowEnabled
        return HoldResult(holding, backOn, loggedOff - holding - backOn)
    }
}
