package app.plainscreen.core.restart

import app.plainscreen.core.parse.PackageList
import app.plainscreen.core.parse.ParseResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RestartEvaluatorTest {
    private val home = "com.example.launcher/.Home"
    private val before = Obs("boot-1", true, home, true, "com.example.launcher")
    private val after = Obs("boot-2", true, home, true, "com.example.launcher")
    private val stable = after
    private val accepted = setOf("com.example.launcher")

    private fun eval(
        b: Obs = before,
        a: Obs = after,
        s: Obs = stable,
        expectedHome: String? = null,
        acc: Set<String> = accepted,
    ) = RestartEvaluator.evaluate(b, a, s, expectedHome, acc)

    @Test
    fun allGoodPasses() {
        val v = eval()
        assertTrue(v.pass)
        assertEquals(emptyList(), v.failures)
    }

    @Test
    fun unchangedBootIdFails() {
        val v = eval(a = after.copy(bootId = "boot-1"), s = stable.copy(bootId = "boot-1"))
        assertEquals(listOf(RestartFailure.NO_REBOOT), v.failures)
        assertEquals(false, v.pass)
    }

    @Test
    fun nullBootIdFails() {
        val v = eval(a = after.copy(bootId = null), s = stable.copy(bootId = null))
        assertEquals(listOf(RestartFailure.NO_REBOOT), v.failures)
    }

    @Test
    fun notBootedFails() {
        val v = eval(a = after.copy(bootCompleted = false))
        assertEquals(listOf(RestartFailure.NOT_BOOTED), v.failures)
    }

    @Test
    fun crashInStabilityWindowFails() {
        val v = eval(s = stable.copy(bootId = "boot-3"))
        assertEquals(listOf(RestartFailure.UNSTABLE), v.failures)
    }

    @Test
    fun changedHomeFails() {
        val v = eval(s = stable.copy(homeResolved = "other/.Home"))
        assertEquals(listOf(RestartFailure.HOME_CHANGED), v.failures)
    }

    @Test
    fun expectedHomeOverridesBeforeHome() {
        val ours = "app.plainscreen/.Launcher"
        val s = stable.copy(homeResolved = ours, foregroundAfterHome = "app.plainscreen")
        assertTrue(eval(s = s, expectedHome = ours, acc = setOf("app.plainscreen")).pass)
        assertEquals(listOf(RestartFailure.HOME_CHANGED), eval(s = s, acc = setOf("app.plainscreen")).failures)
    }

    @Test
    fun unreadableHomeAfterFails() {
        assertEquals(listOf(RestartFailure.HOME_CHANGED), eval(s = stable.copy(homeResolved = null)).failures)
        val nulls = eval(b = before.copy(homeResolved = null), s = stable.copy(homeResolved = null))
        assertEquals(listOf(RestartFailure.HOME_CHANGED), nulls.failures)
        assertEquals(false, nulls.pass)
    }

    @Test
    fun unreadableHomeBeforeFails() {
        val v = eval(b = before.copy(homeResolved = null), s = stable.copy(homeResolved = null), expectedHome = null)
        assertEquals(listOf(RestartFailure.HOME_CHANGED), v.failures)
        assertEquals(listOf(RestartFailure.HOME_CHANGED), eval(b = before.copy(homeResolved = null)).failures)
        assertTrue(eval(b = before.copy(homeResolved = null), expectedHome = home).pass)
    }

    @Test
    fun disabledHomeFails() {
        val v = eval(s = stable.copy(homeEnabled = false))
        assertEquals(listOf(RestartFailure.HOME_DISABLED), v.failures)
    }

    @Test
    fun philipsForwardingPassesByPackage() {
        val resolver = "org.droidtv.homeintentresolver/.Resolver"
        val b = before.copy(homeResolved = resolver, foregroundAfterHome = "org.droidtv.nettvlauncher")
        val s = stable.copy(homeResolved = resolver, foregroundAfterHome = "org.droidtv.nettvlauncher")
        val v = RestartEvaluator.evaluate(b, after.copy(homeResolved = resolver), s, null, setOf("org.droidtv.nettvlauncher"))
        assertTrue(v.pass)
    }

    @Test
    fun brokenForegroundFails() {
        val v = eval(s = stable.copy(foregroundAfterHome = "com.android.settings"))
        assertEquals(listOf(RestartFailure.HOME_BROKEN), v.failures)
    }

    @Test
    fun takeoverEitherPackagePasses() {
        val acc = setOf("com.example.launcher", "app.plainscreen")
        assertTrue(eval(acc = acc).pass)
        assertTrue(eval(s = stable.copy(foregroundAfterHome = "app.plainscreen"), acc = acc).pass)
    }

    @Test
    fun reportsEveryFailure() {
        val v = eval(
            a = after.copy(bootCompleted = false),
            s = stable.copy(bootId = "boot-3", homeResolved = "x", homeEnabled = false, foregroundAfterHome = null),
        )
        assertEquals(
            listOf(
                RestartFailure.NOT_BOOTED, RestartFailure.UNSTABLE, RestartFailure.HOME_CHANGED,
                RestartFailure.HOME_DISABLED, RestartFailure.HOME_BROKEN,
            ),
            v.failures,
        )
    }

    private fun ok(vararg p: String) = ParseResult.Ok(PackageList(p.toSet(), emptySet()))
    private val partial = ParseResult.Partial("x")

    @Test
    fun wouldntStayOffIsReportedNotFailed() {
        val r = RestartEvaluator.holds(setOf("a", "b", "c"), ok("a", "b", "c", "z"), ok("a"))
        assertEquals(HoldResult(setOf("a"), setOf("b", "c"), emptySet()), r)
        assertTrue(eval().pass)
    }

    @Test
    fun partialFullListAllUnknown() {
        assertEquals(HoldResult(emptySet(), emptySet(), setOf("a")), RestartEvaluator.holds(setOf("a"), partial, ok("a")))
    }

    @Test
    fun partialDisabledListAllUnknown() {
        assertEquals(HoldResult(emptySet(), emptySet(), setOf("a")), RestartEvaluator.holds(setOf("a"), ok("a"), partial))
    }

    @Test
    fun emptyDisabledWithLoggedOffAllUnknown() {
        val r = RestartEvaluator.holds(setOf("a", "b"), ok("a", "b", "c"), ok())
        assertEquals(HoldResult(emptySet(), emptySet(), setOf("a", "b")), r)
    }

    @Test
    fun appMissingFromBothListsIsUnknown() {
        val r = RestartEvaluator.holds(setOf("a", "b"), ok("b", "c"), ok("b"))
        assertEquals(HoldResult(setOf("b"), emptySet(), setOf("a")), r)
    }

    @Test
    fun appSeenEnabledWouldntStayOff() {
        val r = RestartEvaluator.holds(setOf("a", "b"), ok("a", "b", "c"), ok("b"))
        assertEquals(HoldResult(setOf("b"), setOf("a"), emptySet()), r)
    }
}
