package app.plainscreen.core

import app.plainscreen.core.device.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals

class TimingTest {
    @Test
    fun valuesMatchDesign() {
        assertEquals(5, Timing.BATCH_MAX)
        assertEquals(15, Timing.BATCH_SETTLE_S)
        assertEquals(30, Timing.HOME_SETTLE_S)
        assertEquals(60, Timing.STABILITY_WINDOW_S)
        assertEquals(240, Timing.RECONNECT_TIMEOUT_S)
        assertEquals(5, Timing.REBOOT_FIRE_TIMEOUT_S)
        assertEquals(30, Timing.CALL_TIMEOUT_S)
        assertEquals(24, Limits.MIN_SDK)
    }

    @Test
    fun deviceTypeHasExactlyTwoEntries() {
        assertEquals(listOf(DeviceType.GOOGLE_TV, DeviceType.ANDROID_TV), DeviceType.entries)
    }
}
