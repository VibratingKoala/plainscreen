package app.plainscreen.core.undo

import app.plainscreen.core.log.AccessibilityAdded
import app.plainscreen.core.log.AccessibilityPrior
import app.plainscreen.core.log.HomeSet
import app.plainscreen.core.log.LauncherInstalled
import app.plainscreen.core.log.LauncherOff
import app.plainscreen.core.log.PackageOff
import app.plainscreen.core.log.Record
import app.plainscreen.core.names.Names
import app.plainscreen.core.parse.ParseResult
import app.plainscreen.core.shell.Cmd
import app.plainscreen.core.shell.Cmds
import app.plainscreen.core.shell.UserId

/**
 * [a11yList] is the [app.plainscreen.core.parse.Parsers.settingValue] read of the live
 * enabled_accessibility_services setting: Ok(null) = unset, Partial = the read failed (state unknown).
 */
data class LiveState(val installed: Set<String>, val a11yList: ParseResult<String?>)

sealed interface UndoStep {
    data class RestoreA11yPrior(val user: Int, val list: String?, val enabled: String?) : UndoStep
    data class Enable(val user: Int, val pkg: String, val launcher: Boolean) : UndoStep
    data class AllowLauncherxListener(val user: Int) : UndoStep
    data class RestoreHome(val user: Int, val prevActivity: String?, val prevRoleHolder: String?) : UndoStep
    data class RemoveA11yComponent(val user: Int, val component: String) : UndoStep
    data class Uninstall(val user: Int, val pkg: String) : UndoStep
}

object UndoPlanner {
    private const val LAUNCHERX = "com.google.android.apps.tv.launcherx"
    private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    private val SERIAL = Regex("[A-Za-z0-9]{1,64}")

    /** Order matters: launchers are re-enabled before our launcher is uninstalled. */
    fun plan(records: List<Record>, live: LiveState): List<UndoStep> {
        val steps = mutableListOf<UndoStep>()
        // Only a successful read showing the list cleared triggers the write-back; an unknown state never does.
        val a11y = live.a11yList
        if (a11y is ParseResult.Ok && a11y.value.isNullOrBlank()) {
            records.filterIsInstance<AccessibilityPrior>().firstOrNull()?.let {
                steps += UndoStep.RestoreA11yPrior(it.user, it.list, it.enabled)
            }
        }
        for (r in records.filterIsInstance<PackageOff>().asReversed()) {
            if (r.pkg in live.installed) steps += UndoStep.Enable(r.user, r.pkg, false)
        }
        for (r in records.filterIsInstance<LauncherOff>().asReversed()) {
            if (r.pkg !in live.installed) continue
            steps += UndoStep.Enable(r.user, r.pkg, true)
            if (r.pkg == LAUNCHERX) steps += UndoStep.AllowLauncherxListener(r.user)
        }
        records.filterIsInstance<HomeSet>().firstOrNull()?.let {
            steps += UndoStep.RestoreHome(it.user, it.prevActivity, it.prevRoleHolder)
        }
        for (r in records.filterIsInstance<AccessibilityAdded>()) {
            steps += UndoStep.RemoveA11yComponent(r.user, r.component)
        }
        for (r in records.filterIsInstance<LauncherInstalled>()) {
            steps += UndoStep.Uninstall(r.user, r.pkg)
        }
        return steps
    }

    /** Never uninstall our launcher while an original launcher could not be re-enabled. */
    fun uninstallAllowed(failedEnables: Set<String>, records: List<Record>): Boolean =
        records.filterIsInstance<LauncherOff>().none { it.pkg in failedEnables }

    /**
     * One guarded shell command for a possibly boot-looping TV. Throws IllegalArgumentException on any token
     * that is not validated. Steps are joined with "; " so one failed enable does not stop the rest.
     */
    fun rescueBatch(records: List<Record>, tvId: String, generation: String, serial: String?): Cmd {
        require(UUID.matches(tvId)) { "invalid tvId" }
        require(UUID.matches(generation)) { "invalid generation" }
        require(serial == null || SERIAL.matches(serial)) { "invalid serial" }
        val other = if (serial == null) "exit 3" else "[ \"\$(getprop ro.serialno)\" = '$serial' ] || exit 3"
        val guard = "f=/data/local/tmp/plainscreen.json; if [ -f \$f ]; then " +
            "grep -q '\"tvId\":\"$tvId\"' \$f && grep -q '\"generation\":\"$generation\"' \$f || exit 3; " +
            "else $other; fi; "
        val cmds = mutableListOf<String>()
        records.filterIsInstance<LauncherOff>().asReversed().forEach { cmds += Cmds.enable(UserId(it.user), it.pkg).text }
        records.filterIsInstance<PackageOff>().asReversed().forEach { cmds += Cmds.enable(UserId(it.user), it.pkg).text }
        records.filterIsInstance<HomeSet>().firstOrNull()?.let { h ->
            h.prevActivity?.takeIf { Names.isComponent(it) }?.let {
                cmds += Cmds.setHomeActivity(UserId(h.user), it).text
            }
        }
        return Cmd(guard + cmds.joinToString("; "))
    }
}
