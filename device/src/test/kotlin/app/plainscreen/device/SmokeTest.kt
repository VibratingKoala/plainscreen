package app.plainscreen.device

import kotlin.test.Test
import kotlin.test.assertTrue

class SmokeTest {
    @Test
    fun conscryptLoadsOnThisOs() {
        assertTrue(org.conscrypt.Conscrypt.isAvailable())
    }
}
