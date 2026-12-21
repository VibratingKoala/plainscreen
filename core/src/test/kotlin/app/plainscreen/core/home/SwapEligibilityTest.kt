package app.plainscreen.core.home

import app.plainscreen.core.device.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwapEligibilityTest {
    private val tv = "com.google.android.tvlauncher"
    private val lean = "com.google.android.leanbacklauncher"
    private val ours = "app.plainscreen"
    private val sys = setOf("SYSTEM")

    private fun decide(
        type: DeviceType = DeviceType.ANDROID_TV,
        classic: Boolean = true,
        strong: Boolean = true,
        home: String? = "$tv/.MainActivity",
        answerers: Set<String> = setOf(tv, ours),
        flags: Map<String, Set<String>> = mapOf(tv to sys, lean to sys),
    ) = SwapEligibility.decide(type, classic, strong, home, answerers, flags, setOf(ours))

    @Test fun googleTvAlwaysTileOnly() =
        assertEquals(SwapDecision.TileOnly(TileOnlyReason.GOOGLE_TV), decide(type = DeviceType.GOOGLE_TV))

    @Test fun wirelessOnlyTileOnly() =
        assertEquals(SwapDecision.TileOnly(TileOnlyReason.NOT_CLASSIC_5555), decide(classic = false))

    @Test fun limitedTierTileOnly() =
        assertEquals(SwapDecision.TileOnly(TileOnlyReason.LIMITED_TIER), decide(strong = false))

    @Test fun nullHomeTileOnly() =
        assertEquals(SwapDecision.TileOnly(TileOnlyReason.HOME_UNKNOWN), decide(home = null))

    @Test fun philipsResolverTileOnly() = assertEquals(
        SwapDecision.TileOnly(TileOnlyReason.HOME_NOT_ALLOWLISTED),
        decide(home = "org.droidtv.homeintentresolver/.Resolver"),
    )

    @Test fun persistentHomeLauncherTileOnly() = assertEquals(
        SwapDecision.TileOnly(TileOnlyReason.HOME_NOT_SWITCHABLE),
        decide(flags = mapOf(tv to setOf("SYSTEM", "PERSISTENT"))),
    )

    @Test fun missingHomeFlagsTileOnly() = assertEquals(
        SwapDecision.TileOnly(TileOnlyReason.HOME_NOT_SWITCHABLE),
        decide(flags = emptyMap()),
    )

    @Test fun settingsAnswererIgnored() = assertEquals(
        SwapDecision.Allowed(setOf(tv)),
        decide(answerers = setOf(tv, ours, "com.android.tv.settings", "com.vendor.tvsetupwizard", "com.x.systemui")),
    )

    @Test fun unknownHomeAnswererTileOnly() = assertEquals(
        SwapDecision.TileOnly(TileOnlyReason.OTHER_ANSWERER_NOT_ALLOWLISTED),
        decide(answerers = setOf(tv, "com.random.launcher")),
    )

    @Test fun persistentOtherAllowlistedExcluded() = assertEquals(
        SwapDecision.Allowed(setOf(tv)),
        decide(
            answerers = setOf(tv, lean),
            flags = mapOf(tv to sys, lean to setOf("SYSTEM", "PERSISTENT")),
        ),
    )

    @Test fun exactLaunchersToDisable() = assertEquals(
        SwapDecision.Allowed(setOf(tv, lean)),
        decide(answerers = setOf(tv, lean, ours)),
    )

    @Test fun homeNotAmongAnswerersTileOnly() = assertEquals(
        SwapDecision.TileOnly(TileOnlyReason.HOME_UNKNOWN),
        decide(answerers = setOf(lean, ours)),
    )

    @Test fun allowedAlwaysContainsHomeLauncher() {
        val d = decide(answerers = setOf(tv, lean, ours)) as SwapDecision.Allowed
        assertTrue(tv in d.launchersToDisable)
    }

    @Test fun missingFlagsOtherAllowlistedExcluded() = assertEquals(
        SwapDecision.Allowed(setOf(tv)),
        decide(answerers = setOf(tv, lean), flags = mapOf(tv to sys)),
    )
}
