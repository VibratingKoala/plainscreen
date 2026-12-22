package app.plainscreen.core.a11y

import app.plainscreen.core.device.DeviceType
import app.plainscreen.core.log.AccessibilityPrior
import app.plainscreen.core.log.Decoded
import app.plainscreen.core.log.TvFile
import app.plainscreen.core.log.TvFileCodec
import app.plainscreen.core.shell.SettingValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A11yListTest {
    private val ours = "app.plainscreen/.HomeService"
    private val talk = "com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"

    @Test
    fun nullListAppendsOnly() {
        assertTrue(A11yList.allValid(null))
        assertEquals(SettingValue.Components(listOf(ours)), A11yList.withComponent(null, ours))
    }

    @Test
    fun literalNullTreatedAsEmpty() {
        assertTrue(A11yList.allValid("null"))
        assertEquals(SettingValue.Components(listOf(ours)), A11yList.withComponent("null", ours))
        assertEquals(SettingValue.Delete, A11yList.withoutComponent("null", ours))
    }

    @Test
    fun shortAndFullFormDeduped() {
        val full = "app.plainscreen/app.plainscreen.HomeService"
        assertEquals(SettingValue.Components(listOf(full)), A11yList.withComponent(full, ours))
        assertEquals(SettingValue.Components(listOf(talk, full)), A11yList.withComponent("$talk:$full", ours))
    }

    @Test
    fun removeLeavesOthers() {
        val full = "app.plainscreen/app.plainscreen.HomeService"
        assertEquals(SettingValue.Components(listOf(talk)), A11yList.withoutComponent("$talk:$full", ours))
    }

    @Test
    fun removeLastDeletes() {
        assertEquals(SettingValue.Delete, A11yList.withoutComponent(ours, ours))
    }

    @Test
    fun allValidFalseOnDollar() {
        assertFalse(A11yList.allValid("com.x.y/com.x.y.Outer\$Inner"))
        assertFalse(A11yList.allValid("$talk:com.x.y/com.x.y.Outer\$Inner"))
    }

    @Test
    fun invalidListThrows() {
        val bad = "com.x.y/com.x.y.Outer\$Inner"
        assertFailsWith<IllegalStateException> { A11yList.withComponent(bad, ours) }
        assertFailsWith<IllegalStateException> { A11yList.withoutComponent(bad, ours) }
    }

    @Test
    fun normalisedDropsEmptiesAndNull() {
        assertNull(A11yList.normalised(null))
        assertNull(A11yList.normalised("null"))
        assertNull(A11yList.normalised(" null \n"))
        assertNull(A11yList.normalised(""))
        assertNull(A11yList.normalised(" : :"))
        assertEquals("$talk:$ours", A11yList.normalised(" $talk : :$ours:\r\n"))
    }

    @Test
    fun normalisedValidListAlwaysPassesCodec() {
        val id = "123e4567-e89b-12d3-a456-426614174000"
        val gen = "00000000-0000-4000-8000-000000000001"
        val inputs = listOf(ours, talk, "$talk:$ours", ":$ours:", " $ours ", "$talk::$ours\r\n", "$ours:$talk:a.b/.C")
        for (raw in inputs) {
            assertTrue(A11yList.allValid(raw))
            val f = TvFile(1, id, DeviceType.GOOGLE_TV, gen, false, listOf(AccessibilityPrior(0, A11yList.normalised(raw), "1")))
            assertEquals(Decoded.Ok(f), TvFileCodec.decode(TvFileCodec.encode(f)), "for '$raw'")
        }
    }
}
