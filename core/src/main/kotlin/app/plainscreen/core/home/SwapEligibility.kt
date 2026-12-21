package app.plainscreen.core.home

import app.plainscreen.core.device.DeviceType

enum class TileOnlyReason {
    GOOGLE_TV,
    NOT_CLASSIC_5555,
    LIMITED_TIER,
    HOME_UNKNOWN,
    HOME_NOT_ALLOWLISTED,
    HOME_NOT_SWITCHABLE,
    OTHER_ANSWERER_NOT_ALLOWLISTED,
}

sealed interface SwapDecision {
    data class Allowed(val launchersToDisable: Set<String>) : SwapDecision
    data class TileOnly(val reason: TileOnlyReason) : SwapDecision
}

/** Decides whether replacing the stock launcher is safe; any doubt means app tile only. */
object SwapEligibility {
    val ALLOWLIST = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
        "com.mitv.tvhome",
    )
    val REFUSE_EXACT = setOf(
        "com.android.settings",
        "com.android.tv.settings",
        "com.android.systemui",
        "com.android.provision",
        "org.droidtv.homeintentresolver",
    )
    val REFUSE_CONTAINS = listOf("setup", "wraith", "provision", "systemui", "tvcenter", ".tv.framework", ".tvinput")

    private fun switchable(pkg: String, flags: Map<String, Set<String>>): Boolean {
        val f = flags[pkg] ?: return false
        return "PERSISTENT" !in f
    }

    fun decide(
        type: DeviceType,
        onClassic5555: Boolean,
        strongTier: Boolean,
        homeResolvedComponent: String?,
        homeAnswerers: Set<String>,
        flags: Map<String, Set<String>>,
        ourPackages: Set<String>,
    ): SwapDecision {
        if (type == DeviceType.GOOGLE_TV) return SwapDecision.TileOnly(TileOnlyReason.GOOGLE_TV)
        if (!onClassic5555) return SwapDecision.TileOnly(TileOnlyReason.NOT_CLASSIC_5555)
        if (!strongTier) return SwapDecision.TileOnly(TileOnlyReason.LIMITED_TIER)
        if (homeResolvedComponent == null) return SwapDecision.TileOnly(TileOnlyReason.HOME_UNKNOWN)
        val homePkg = homeResolvedComponent.substringBefore('/')
        if (homePkg !in ALLOWLIST) return SwapDecision.TileOnly(TileOnlyReason.HOME_NOT_ALLOWLISTED)
        if (!switchable(homePkg, flags)) return SwapDecision.TileOnly(TileOnlyReason.HOME_NOT_SWITCHABLE)
        if (homePkg !in homeAnswerers) return SwapDecision.TileOnly(TileOnlyReason.HOME_UNKNOWN)

        val others = (homeAnswerers - ourPackages - REFUSE_EXACT)
            .filter { p -> REFUSE_CONTAINS.none { p.contains(it) } }
        if (others.any { it !in ALLOWLIST }) {
            return SwapDecision.TileOnly(TileOnlyReason.OTHER_ANSWERER_NOT_ALLOWLISTED)
        }
        val toDisable = others.filter { switchable(it, flags) }.toSet()
        if (toDisable.isEmpty() || homePkg !in toDisable) return SwapDecision.TileOnly(TileOnlyReason.HOME_UNKNOWN)
        return SwapDecision.Allowed(toDisable)
    }
}
