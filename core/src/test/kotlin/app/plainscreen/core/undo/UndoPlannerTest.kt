package app.plainscreen.core.undo

import app.plainscreen.core.log.AccessibilityAdded
import app.plainscreen.core.log.AccessibilityPrior
import app.plainscreen.core.log.HomeSet
import app.plainscreen.core.log.LauncherInstalled
import app.plainscreen.core.log.LauncherOff
import app.plainscreen.core.log.PackageOff
import app.plainscreen.core.log.TvFile
import app.plainscreen.core.log.TvFileCodec
import app.plainscreen.core.device.DeviceType
import app.plainscreen.core.parse.ParseResult
import app.plainscreen.core.shell.TvLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UndoPlannerTest {
    private val tvId = "123e4567-e89b-12d3-a456-426614174000"
    private val gen = "223e4567-e89b-12d3-a456-426614174001"
    private val launcherx = "com.google.android.apps.tv.launcherx"
    @Test fun rescueGuardUsesTvLogPath() = assertTrue(guard.contains("f=" + TvLog.PATH))

    private val guard = "f=/data/local/tmp/plainscreen.json; if [ -f \$f ]; then " +
        "grep -q '\"tvId\":\"$tvId\"' \$f && grep -q '\"generation\":\"$gen\"' \$f || exit 3; " +
        "else [ \"\$(getprop ro.serialno)\" = 'SER123' ] || exit 3; fi; "

    private val all = listOf(
        AccessibilityPrior(0, "a/b.C", "1"),
        PackageOff(0, "com.a.one"),
        PackageOff(0, "com.a.two"),
        LauncherOff(0, "com.l.one"),
        LauncherOff(0, launcherx),
        HomeSet(0, "com.old/.Home", null),
        AccessibilityAdded(0, "app.plainscreen/app.plainscreen.Svc"),
        LauncherInstalled(0, "app.plainscreen.launcher", 5),
    )
    private val allInstalled = LiveState(
        setOf("com.a.one", "com.a.two", "com.l.one", launcherx, "app.plainscreen.launcher"),
        ParseResult.Ok(null),
    )

    @Test
    fun orderIsPriorPackagesLaunchersHomeA11yUninstall() {
        assertEquals(
            listOf(
                UndoStep.RestoreA11yPrior(0, "a/b.C", "1"),
                UndoStep.Enable(0, "com.a.two", false),
                UndoStep.Enable(0, "com.a.one", false),
                UndoStep.Enable(0, launcherx, true),
                UndoStep.AllowLauncherxListener(0),
                UndoStep.Enable(0, "com.l.one", true),
                UndoStep.RestoreHome(0, "com.old/.Home", null),
                UndoStep.RemoveA11yComponent(0, "app.plainscreen/app.plainscreen.Svc"),
                UndoStep.Uninstall(0, "app.plainscreen.launcher"),
            ),
            UndoPlanner.plan(all, allInstalled),
        )
    }

    @Test
    fun priorSkippedWhenListPresent() {
        val plan = UndoPlanner.plan(all, allInstalled.copy(a11yList = ParseResult.Ok("x/y.Z")))
        assertTrue(plan.none { it is UndoStep.RestoreA11yPrior })
        assertTrue(UndoPlanner.plan(all, allInstalled.copy(a11yList = ParseResult.Ok("  "))).first() is UndoStep.RestoreA11yPrior)
        assertTrue(UndoPlanner.plan(all, allInstalled.copy(a11yList = ParseResult.Ok(null))).first() is UndoStep.RestoreA11yPrior)
    }

    @Test
    fun priorNotRestoredWhenListUnreadable() {
        val plan = UndoPlanner.plan(all, allInstalled.copy(a11yList = ParseResult.Partial("empty setting read")))
        assertTrue(plan.none { it is UndoStep.RestoreA11yPrior })
        assertTrue(plan.isNotEmpty())
    }

    @Test
    fun notInstalledSkipped() {
        val plan = UndoPlanner.plan(all, LiveState(setOf("com.a.one", "com.l.one"), ParseResult.Ok("x")))
        assertEquals(
            listOf(UndoStep.Enable(0, "com.a.one", false), UndoStep.Enable(0, "com.l.one", true)),
            plan.filterIsInstance<UndoStep.Enable>(),
        )
        assertTrue(plan.none { it is UndoStep.AllowLauncherxListener })
    }

    @Test
    fun launcherxGetsListenerRestore() {
        val plan = UndoPlanner.plan(listOf(LauncherOff(0, launcherx)), LiveState(setOf(launcherx), ParseResult.Ok("x")))
        assertEquals(listOf(UndoStep.Enable(0, launcherx, true), UndoStep.AllowLauncherxListener(0)), plan)
    }

    @Test
    fun uninstallBlockedWhenLauncherEnableFailed() {
        assertFalse(UndoPlanner.uninstallAllowed(setOf("com.l.one"), all))
        assertTrue(UndoPlanner.uninstallAllowed(setOf("com.a.one"), all))
        assertTrue(UndoPlanner.uninstallAllowed(emptySet(), all))
    }

    @Test
    fun alreadyOffPackagesNeverAppear() {
        val plan = UndoPlanner.plan(listOf(HomeSet(0, null, null)), LiveState(setOf("com.already.off"), ParseResult.Ok("x")))
        assertEquals(listOf<UndoStep>(UndoStep.RestoreHome(0, null, null)), plan)
    }

    @Test
    fun rescueBatchGuardsAndOrders() {
        val records = listOf(LauncherOff(0, "com.google.android.tvlauncher"), PackageOff(0, "com.tcl.dashboard"))
        assertEquals(
            guard + "pm enable --user 0 'com.google.android.tvlauncher'; pm enable --user 0 'com.tcl.dashboard'",
            UndoPlanner.rescueBatch(records, tvId, gen, "SER123").text,
        )
        val reordered = UndoPlanner.rescueBatch(
            listOf(PackageOff(0, "com.tcl.dashboard"), LauncherOff(0, "com.l.one"), HomeSet(0, "com.old/.Home", null)),
            tvId, gen, "SER123",
        ).text
        assertTrue(reordered.startsWith(guard))
        assertEquals(
            guard + "pm enable --user 0 'com.l.one'; pm enable --user 0 'com.tcl.dashboard'; " +
                "cmd package set-home-activity --user 0 'com.old/.Home'",
            reordered,
        )
        assertFalse(reordered.contains("&&" + " pm"))
    }

    @Test
    fun rescueBatchRejectsBadSerial() {
        val r = listOf(PackageOff(0, "com.a.one"))
        for (bad in listOf("", "a'b", "a b", "a;b", "x".repeat(65), "a\$(id)")) {
            assertFailsWith<IllegalArgumentException> { UndoPlanner.rescueBatch(r, tvId, gen, bad) }
        }
        assertFailsWith<IllegalArgumentException> { UndoPlanner.rescueBatch(r, "bad'id", gen, "S") }
        assertFailsWith<IllegalArgumentException> { UndoPlanner.rescueBatch(r, tvId, gen.uppercase(), "S") }
        assertTrue(UndoPlanner.rescueBatch(r, tvId, gen, null).text.contains("else exit 3; fi; pm enable"))
    }

    @Test
    fun rescueGuardNeedlesMatchEncodedLogFile() {
        // Couples the shell guard to the real log format: if encoding changes, Rescue must not silently exit 3.
        val records = listOf(
            AccessibilityPrior(0, "com.a.b/.X", "1"), PackageOff(0, "com.a.one"), LauncherOff(0, launcherx),
            HomeSet(0, "com.old.x/.Home", "com.old.x"), AccessibilityAdded(0, "app.plainscreen/app.plainscreen.Svc"),
            LauncherInstalled(0, "app.plainscreen.launcher", 5),
        )
        for (takeover in listOf(false, true)) for (type in DeviceType.entries) {
            val encoded = TvFileCodec.encode(TvFile(1, tvId, type, gen, takeover, records))
            val text = UndoPlanner.rescueBatch(records, tvId, gen, "SER123").text
            val needles = Regex("grep -q '([^']*)'").findAll(text).map { it.groupValues[1] }.toList()
            assertEquals(2, needles.size)
            for (n in needles) assertTrue(n in encoded, "needle $n not in $encoded")
            assertFalse(text.contains("grep -q '\"tvId\":\"$gen\"'"))
        }
    }
}
