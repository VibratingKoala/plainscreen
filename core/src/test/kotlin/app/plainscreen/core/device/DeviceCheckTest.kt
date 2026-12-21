package app.plainscreen.core.device

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceCheckTest {
    private val ours = setOf("app.plainscreen.tv")
    private val launcherx = "com.google.android.apps.tv.launcherx"

    private fun detect(
        sdk: Int? = 34,
        fireos: String = "",
        packages: Set<String> = emptySet(),
        leanback: Set<String>? = emptySet(),
    ) = detectDevice(sdk, fireos, packages, leanback, ours)

    @Test fun googleTvByLauncherx() =
        assertEquals(DeviceCheck.Supported(DeviceType.GOOGLE_TV), detect(packages = setOf(launcherx)))

    @Test fun androidTvByLeanback() =
        assertEquals(DeviceCheck.Supported(DeviceType.ANDROID_TV), detect(leanback = setOf("com.example.tv")))

    @Test fun oursExcludedFromLeanbackCount() {
        assertEquals(DeviceCheck.Refused(RefusedReason.NOT_A_TV), detect(leanback = setOf("app.plainscreen.tv")))
        assertEquals(DeviceCheck.Refused(RefusedReason.NOT_A_TV), detect(leanback = setOf("com.ansub.tvhome")))
        assertEquals(
            DeviceCheck.Supported(DeviceType.ANDROID_TV),
            detect(leanback = setOf("app.plainscreen.tv", "com.example.tv")),
        )
    }

    @Test fun fireOsRefused() {
        val refused = DeviceCheck.Refused(RefusedReason.FIRE_OS)
        assertEquals(refused, detect(fireos = "6.2"))
        assertEquals(refused, detect(packages = setOf("com.amazon.tv.launcher", launcherx)))
    }

    @Test fun sdk23Refused() =
        assertEquals(DeviceCheck.Refused(RefusedReason.ANDROID_TOO_OLD), detect(sdk = 23, fireos = "6.2"))

    @Test fun unreadableRefused() {
        val refused = DeviceCheck.Refused(RefusedReason.UNREADABLE)
        assertEquals(refused, detect(sdk = null))
        assertEquals(refused, detect(leanback = null))
    }

    @Test fun phoneRefused() =
        assertEquals(DeviceCheck.Refused(RefusedReason.NOT_A_TV), detect())
}
