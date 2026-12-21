package app.plainscreen.core.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleBookTest {
    private val book = RuleBook.bundled()

    private fun count(list: RuleList) = book.entries.count { it.list == list }

    @Test fun bundledCountsMatchCandidates() {
        assertEquals(76, count(RuleList.NEVER))
        assertEquals(14, count(RuleList.KEEP))
        assertEquals(27, count(RuleList.SAFE))
    }

    @Test fun micmanagerInKeepAndSafe() {
        assertEquals(setOf(RuleList.KEEP, RuleList.SAFE), book.listsFor("com.tcl.micmanager"))
        assertEquals("TCL microphone manager", book.entry("com.tcl.micmanager", RuleList.KEEP)?.name)
    }

    @Test fun launcherxIsNever() {
        assertEquals(setOf(RuleList.NEVER), book.listsFor("com.google.android.apps.tv.launcherx"))
    }

    @Test fun philipsSourcesCredited() {
        assertEquals(
            "https://tvdebloat.com/data/sources/philips-50pus8517.txt",
            book.entry("org.droidtv.xtv", RuleList.NEVER)?.source,
        )
        assertEquals("https://tvslim.app/packages/", book.entry("org.droidtv.playtv", RuleList.NEVER)?.source)
        assertEquals("tv-detox candidates.sh", book.entry("com.android.settings", RuleList.NEVER)?.source)
    }

    @Test fun sourceCountsMatchCandidateBlocks() {
        val slim = "https://tvslim.app/packages/"
        val debloat = "https://tvdebloat.com/data/sources/philips-50pus8517.txt"
        assertEquals(8, book.entries.count { it.source == slim })
        assertEquals(6, book.entries.count { it.source == debloat })
        assertTrue(book.entries.filter { it.source != slim && it.source != debloat }.all { it.source == "tv-detox candidates.sh" })
        assertEquals(slim, book.entry("org.droidtv.tv.tptvservice", RuleList.NEVER)?.source)
        assertEquals(debloat, book.entry("org.droidtv.aurora", RuleList.NEVER)?.source)
    }

    @Test fun everyReasonPlainLanguage() {
        for (e in book.entries) {
            val r = e.reason.lowercase()
            assertTrue(listOf("adb", "package", "apk").none { it in r }, "${e.pkg}: ${e.reason}")
        }
    }

    @Test fun loadRejectsInvalidPackage() {
        val bad = """{"version":1,"entries":[{"pkg":"a b;rm","list":"NEVER","name":"x","reason":"y","source":"z"}]}"""
        assertFailsWith<IllegalArgumentException> { RuleBook.load(bad) }
        val badList = """{"version":1,"entries":[{"pkg":"com.a.b","list":"MAYBE","name":"x","reason":"y","source":"z"}]}"""
        assertFailsWith<IllegalArgumentException> { RuleBook.load(badList) }
    }

    @Test fun candidatesWinsOverDebloatMd() {
        assertEquals(setOf(RuleList.KEEP), book.listsFor("com.google.android.apps.mediashell"))
        assertTrue(book.listsFor("com.tcl.videoplayer").isEmpty())
        assertNull(book.entry("com.tcl.videoplayer", RuleList.SAFE))
        assertNotNull(book.entry("com.tcl.micmanager", RuleList.SAFE))
    }
}
