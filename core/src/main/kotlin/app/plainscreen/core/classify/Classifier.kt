package app.plainscreen.core.classify

import app.plainscreen.core.parse.PackageList
import app.plainscreen.core.parse.WifiState
import app.plainscreen.core.rules.RuleBook
import app.plainscreen.core.rules.RuleList

data class TvSnapshot(
    val packages: PackageList,
    val baselineOff: Set<String>,
    val userInstalled: Set<String>,
    val flags: Map<String, Set<String>>,
    val wifi: WifiState,
    val homeAnswerers: Set<String>,
    val imePackages: Set<String>,
    val a11yPackages: Set<String>,
    val tvInputPackages: Set<String>,
    val ourPackages: Set<String>,
)

enum class KeepReason(val text: String) {
    INVALID_NAME("We can't safely handle this app's name."),
    HOME("This is a Home screen. Only the Home step changes Home screens."),
    INPUT_METHOD("This is a keyboard your TV uses."),
    ACCESSIBILITY("This is an accessibility service that's switched on."),
    TV_INPUT("This provides one of your TV's inputs."),
    OURS("This is part of Plainscreen."),
    FLAGS_UNREADABLE("We couldn't read enough about this app to be sure."),
    PERSISTENT("Android keeps this running, so switching it off wouldn't stick."),
    WIFI_SAVER("This app saved your Wi-Fi; switching it off would erase the network."),
    WIFI_UNREADABLE("We couldn't check which app saved your Wi-Fi, so everything is locked until we can."),
    NEVER_LIST("Your TV needs this to start or keep working."),
    UNKNOWN_SYSTEM("We don't know what this does on your TV."),
}

sealed interface Verdict {
    data class Keep(val reason: KeepReason) : Verdict
    data class YourCall(val text: String) : Verdict
    data class Recommended(val text: String) : Verdict
    data object AlreadyOff : Verdict
}

/** Decides what may be switched off. First match wins; anything unsure is Keep. */
object Classifier {
    private const val USER_TEXT = "You installed this. Switch off only if you don't use it."

    fun classify(s: TvSnapshot, rules: RuleBook): Map<String, Verdict> {
        val out = LinkedHashMap<String, Verdict>()
        for (pkg in s.packages.invalid) out[pkg] = Verdict.Keep(KeepReason.INVALID_NAME)
        for (pkg in s.packages.valid) if (pkg !in out) out[pkg] = one(pkg, s, rules)
        return out
    }

    private fun one(pkg: String, s: TvSnapshot, rules: RuleBook): Verdict {
        if (pkg in s.baselineOff) return Verdict.AlreadyOff
        val flags = s.flags[pkg]
        val wifi = s.wifi
        return when {
            pkg in s.homeAnswerers -> Verdict.Keep(KeepReason.HOME)
            pkg in s.imePackages -> Verdict.Keep(KeepReason.INPUT_METHOD)
            pkg in s.a11yPackages -> Verdict.Keep(KeepReason.ACCESSIBILITY)
            pkg in s.tvInputPackages -> Verdict.Keep(KeepReason.TV_INPUT)
            pkg in s.ourPackages -> Verdict.Keep(KeepReason.OURS)
            flags == null -> Verdict.Keep(KeepReason.FLAGS_UNREADABLE)
            "PERSISTENT" in flags -> Verdict.Keep(KeepReason.PERSISTENT)
            wifi is WifiState.Unreadable -> Verdict.Keep(KeepReason.WIFI_UNREADABLE)
            wifi is WifiState.Readable && pkg in wifi.savers -> Verdict.Keep(KeepReason.WIFI_SAVER)
            RuleList.NEVER in rules.listsFor(pkg) -> Verdict.Keep(KeepReason.NEVER_LIST)
            RuleList.KEEP in rules.listsFor(pkg) -> Verdict.YourCall(rules.entry(pkg, RuleList.KEEP)!!.reason)
            RuleList.SAFE in rules.listsFor(pkg) -> Verdict.Recommended(rules.entry(pkg, RuleList.SAFE)!!.reason)
            pkg in s.userInstalled -> Verdict.YourCall(USER_TEXT)
            else -> Verdict.Keep(KeepReason.UNKNOWN_SYSTEM)
        }
    }
}
