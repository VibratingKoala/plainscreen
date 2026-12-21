package app.plainscreen.core.classify

import app.plainscreen.core.classify.KeepReason.*
import app.plainscreen.core.parse.PackageList
import app.plainscreen.core.parse.WifiState
import app.plainscreen.core.rules.RuleBook
import app.plainscreen.core.rules.RuleEntry
import app.plainscreen.core.rules.RuleList
import kotlin.test.Test
import kotlin.test.assertEquals

class ClassifierTest {
    private val rules = RuleBook(
        listOf(
            RuleEntry("com.never.app", RuleList.NEVER, "n", "never reason", "t"),
            RuleEntry("com.keep.app", RuleList.KEEP, "k", "keep reason", "t"),
            RuleEntry("com.safe.app", RuleList.SAFE, "s", "safe reason", "t"),
            RuleEntry("com.both.app", RuleList.KEEP, "b", "both keep reason", "t"),
            RuleEntry("com.both.app", RuleList.SAFE, "b", "both safe reason", "t"),
            RuleEntry("com.tv.input", RuleList.SAFE, "i", "input safe", "t"),
        )
    )
    private val userText = "You installed this. Switch off only if you don't use it."

    private fun snap(
        valid: Set<String> = emptySet(),
        invalid: Set<String> = emptySet(),
        baselineOff: Set<String> = emptySet(),
        user: Set<String> = emptySet(),
        flags: Map<String, Set<String>>? = null,
        wifi: WifiState = WifiState.Readable(emptySet()),
        home: Set<String> = emptySet(),
        ime: Set<String> = emptySet(),
        a11y: Set<String> = emptySet(),
        tvInput: Set<String> = emptySet(),
        ours: Set<String> = emptySet(),
    ) = TvSnapshot(
        PackageList(valid, invalid), baselineOff, user,
        flags ?: valid.associateWith { setOf("SYSTEM") },
        wifi, home, ime, a11y, tvInput, ours,
    )

    private fun one(s: TvSnapshot, pkg: String) = Classifier.classify(s, rules).getValue(pkg)

    @Test fun homeAnswererLocked() {
        assertEquals(Verdict.Keep(HOME), one(snap(valid = setOf("com.google.android.tvlauncher"), home = setOf("com.google.android.tvlauncher")), "com.google.android.tvlauncher"))
    }
    @Test fun imeLocked() = assertEquals(Verdict.Keep(INPUT_METHOD), one(snap(valid = setOf("com.safe.app"), ime = setOf("com.safe.app")), "com.safe.app"))
    @Test fun a11yLocked() = assertEquals(Verdict.Keep(ACCESSIBILITY), one(snap(valid = setOf("com.safe.app"), a11y = setOf("com.safe.app")), "com.safe.app"))
    @Test fun tvInputLocked() = assertEquals(Verdict.Keep(TV_INPUT), one(snap(valid = setOf("com.tv.input"), tvInput = setOf("com.tv.input")), "com.tv.input"))
    @Test fun oursLocked() = assertEquals(Verdict.Keep(OURS), one(snap(valid = setOf("app.plainscreen.home.dev"), ours = setOf("app.plainscreen.home.dev")), "app.plainscreen.home.dev"))
    @Test fun missingFlagsLocked() = assertEquals(Verdict.Keep(FLAGS_UNREADABLE), one(snap(valid = setOf("com.safe.app"), flags = emptyMap()), "com.safe.app"))
    @Test fun persistentLocked() = assertEquals(Verdict.Keep(PERSISTENT), one(snap(valid = setOf("com.safe.app"), flags = mapOf("com.safe.app" to setOf("SYSTEM", "PERSISTENT"))), "com.safe.app"))
    @Test fun wifiSaverLocked() = assertEquals(Verdict.Keep(WIFI_SAVER), one(snap(valid = setOf("com.safe.app"), wifi = WifiState.Readable(setOf("com.safe.app"))), "com.safe.app"))
    @Test fun neverListLocked() = assertEquals(Verdict.Keep(NEVER_LIST), one(snap(valid = setOf("com.never.app")), "com.never.app"))
    @Test fun micmanagerIsYourCall() {
        val b = RuleBook.bundled()
        val s = snap(valid = setOf("com.tcl.micmanager"))
        val v = Classifier.classify(s, b).getValue("com.tcl.micmanager")
        assertEquals(Verdict.YourCall(b.entry("com.tcl.micmanager", RuleList.KEEP)!!.reason), v)
    }
    @Test fun keepListIsYourCall() = assertEquals(Verdict.YourCall("keep reason"), one(snap(valid = setOf("com.keep.app")), "com.keep.app"))
    @Test fun keepBeatsSafe() = assertEquals(Verdict.YourCall("both keep reason"), one(snap(valid = setOf("com.both.app")), "com.both.app"))
    @Test fun safeIsRecommended() = assertEquals(Verdict.Recommended("safe reason"), one(snap(valid = setOf("com.safe.app")), "com.safe.app"))
    @Test fun userInstalledUnknownIsYourCall() = assertEquals(Verdict.YourCall(userText), one(snap(valid = setOf("com.some.user"), user = setOf("com.some.user")), "com.some.user"))
    @Test fun unknownSystemLocked() = assertEquals(Verdict.Keep(UNKNOWN_SYSTEM), one(snap(valid = setOf("com.some.sys")), "com.some.sys"))

    @Test fun wifiUnreadableLocksEverything() {
        val s = snap(
            valid = setOf("com.safe.app", "com.some.user", "com.home.app"),
            user = setOf("com.some.user"), home = setOf("com.home.app"),
            wifi = WifiState.Unreadable("x"),
        )
        val r = Classifier.classify(s, rules)
        assertEquals(Verdict.Keep(WIFI_UNREADABLE), r["com.safe.app"])
        assertEquals(Verdict.Keep(WIFI_UNREADABLE), r["com.some.user"])
        assertEquals(Verdict.Keep(HOME), r["com.home.app"])
    }
    @Test fun noWifiHardwareSkipsRule() =
        assertEquals(Verdict.Recommended("safe reason"), one(snap(valid = setOf("com.safe.app"), wifi = WifiState.NoHardware), "com.safe.app"))
    @Test fun alreadyOffBeforePrecedence() =
        assertEquals(Verdict.AlreadyOff, one(snap(valid = setOf("com.never.app"), baselineOff = setOf("com.never.app"), home = setOf("com.never.app")), "com.never.app"))
    @Test fun invalidBeatsAlreadyOff() =
        assertEquals(Verdict.Keep(INVALID_NAME), one(snap(invalid = setOf("a.b\$c"), baselineOff = setOf("a.b\$c")), "a.b\$c"))
    @Test fun oddNamesAreLockedNeverSelectable() {
        val odd = setOf("android", "a.b\$c", "com.é.x", "a." + "b".repeat(298))
        val r = Classifier.classify(snap(invalid = odd), rules)
        assertEquals(odd, r.keys)
        odd.forEach { assertEquals(Verdict.Keep(INVALID_NAME), r[it]) }
    }
    @Test fun truncatedDumpLeavesMissingPackagesLocked() {
        val pkgs = (1..10).map { "com.p$it.app" }.toSet()
        val have = pkgs.take(5).toSet()
        val r = Classifier.classify(snap(valid = pkgs, flags = have.associateWith { setOf("SYSTEM") }), rules)
        pkgs.forEach { assertEquals(if (it in have) Verdict.Keep(UNKNOWN_SYSTEM) else Verdict.Keep(FLAGS_UNREADABLE), r[it]) }
    }
    @Test fun computedLockBeatsSafeList() =
        assertEquals(Verdict.Keep(INPUT_METHOD), one(snap(valid = setOf("com.safe.app"), ime = setOf("com.safe.app"), user = setOf("com.safe.app")), "com.safe.app"))
    @Test fun unlockAfterSuccessfulRead() {
        val base = snap(valid = setOf("com.safe.app"), wifi = WifiState.Unreadable("x"))
        assertEquals(Verdict.Keep(WIFI_UNREADABLE), one(base, "com.safe.app"))
        assertEquals(Verdict.Recommended("safe reason"), one(base.copy(wifi = WifiState.Readable(emptySet())), "com.safe.app"))
    }
}
