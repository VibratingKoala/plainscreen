package app.plainscreen.core.restart

import app.plainscreen.core.parse.PackageList
import app.plainscreen.core.parse.ParseResult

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
     * An app is "wouldn't stay off" only with evidence: it is absent from the disabled list but present in the
     * full package list. Fail closed (everything lands in [HoldResult.unknown]) when either read is Partial, or
     * when apps were logged off but the disabled list came back empty (an unreliable read).
     * Otherwise [HoldResult.holding] is loggedOff in the disabled list; an app in neither list is unknown.
     */
    fun holds(
        loggedOff: Set<String>,
        fullList: ParseResult<PackageList>,
        disabledList: ParseResult<PackageList>,
    ): HoldResult {
        val allUnknown = HoldResult(emptySet(), emptySet(), loggedOff)
        if (fullList !is ParseResult.Ok || disabledList !is ParseResult.Ok) return allUnknown
        val full = fullList.value.valid
        val disabled = disabledList.value.valid
        if (loggedOff.isNotEmpty() && disabled.isEmpty()) return allUnknown
        val holding = loggedOff intersect disabled
        val nowEnabled = full - disabled
        val wouldntStayOff = (loggedOff - disabled) intersect nowEnabled
        return HoldResult(holding, wouldntStayOff, loggedOff - holding - wouldntStayOff)
    }
}
