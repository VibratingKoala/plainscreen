package app.plainscreen.core.parse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParsersTest {
    private fun <T> ok(r: ParseResult<T>): T = assertIs<ParseResult.Ok<T>>(r).value

    @Test fun packageListRequiresMarkerWhenAsked() {
        assertIs<ParseResult.Partial>(Parsers.packageList("", true))
        assertIs<ParseResult.Partial>(Parsers.packageList("Error: garbage\n", true))
        assertEquals(setOf("com.a.b"), ok(Parsers.packageList("package:com.a.b\n", true)).valid)
    }

    @Test fun disabledListMayBeEmpty() {
        assertEquals(PackageList(emptySet(), emptySet()), ok(Parsers.packageList("", false)))
    }

    @Test fun invalidNamesSeparated() {
        val r = ok(Parsers.packageList("package:com.a.b\npackage:bad name\npackage:x\n", true))
        assertEquals(setOf("com.a.b"), r.valid)
        assertEquals(setOf("bad name", "x"), r.invalid)
    }

    @Test fun crlfOutputParsesSameAsLf() {
        val lf = "package:com.a.b\npackage:com.c.d\n"
        assertEquals(Parsers.packageList(lf, true), Parsers.packageList(lf.replace("\n", "\r\n"), true))
        assertEquals("30", Parsers.stringProp("30\r\n"))
        assertEquals(0, Parsers.currentUser("0\r\n"))
    }

    private val flagsDump = """
        Packages:
          Package [com.a] (abc):
            userId=1000
            pkgFlags=[ SYSTEM HAS_CODE PERSISTENT ]
            privateFlags=[ PRIVATE_FLAG_X ]
            pkgFlags=[ OTHER ]
          Package [com.b] (def):
            userId=1001
          Package [com.c] (ghi):
            pkgFlags=[ HAS_CODE ]
    """.trimIndent()

    @Test fun flagsFirstPkgFlagsWins() {
        val m = ok(Parsers.packageFlags(flagsDump))
        assertEquals(setOf("SYSTEM", "HAS_CODE", "PERSISTENT"), m["com.a"])
        assertEquals(setOf("HAS_CODE"), m["com.c"])
    }

    @Test fun flagsMissingForUnreachedPackage() {
        val m = ok(Parsers.packageFlags(flagsDump))
        assertTrue("com.b" !in m)
    }

    @Test fun conflictingDuplicateRecordsMergePersistent() {
        val d = """
            Package [com.a] (one):
              pkgFlags=[ SYSTEM HAS_CODE ]
            Package [com.b] (two):
              pkgFlags=[ HAS_CODE ]
            Package [com.a] (three):
              pkgFlags=[ SYSTEM PERSISTENT ]
        """.trimIndent()
        val m = ok(Parsers.packageFlags(d))
        assertEquals(setOf("SYSTEM", "HAS_CODE", "PERSISTENT"), m["com.a"])
        assertEquals(setOf("HAS_CODE"), m["com.b"])
    }

    @Test fun emptyPkgFlagsTreatedAsMissing() {
        val d = """
            Package [com.empty] (one):
              pkgFlags=[ ]
            Package [com.half] (two):
              pkgFlags=[]
            Package [com.half] (three):
              pkgFlags=[ SYSTEM ]
            Package [com.full] (four):
              pkgFlags=[ PERSISTENT ]
            Package [com.full] (five):
              pkgFlags=[ ]
        """.trimIndent()
        val m = ok(Parsers.packageFlags(d))
        assertTrue("com.empty" !in m)
        assertEquals(setOf("SYSTEM"), m["com.half"])
        assertEquals(setOf("PERSISTENT"), m["com.full"])
    }

    @Test fun packageFlagsCrlfParsesSameAsLf() {
        assertEquals(Parsers.packageFlags(flagsDump), Parsers.packageFlags(flagsDump.replace("\n", "\r\n")))
        assertEquals(setOf("SYSTEM", "HAS_CODE", "PERSISTENT"), ok(Parsers.packageFlags(flagsDump.replace("\n", "\r\n")))["com.a"])
    }

    @Test fun partialDumpWithoutMarkersIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.packageFlags(""))
        assertIs<ParseResult.Partial>(Parsers.packageFlags("pkgFlags=[ SYSTEM ]\n"))
    }

    @Test fun emptyFeaturesIsUnreadable() {
        assertIs<WifiState.Unreadable>(Parsers.wifi("", "Wi-Fi is enabled"))
        assertIs<WifiState.Unreadable>(Parsers.wifi("error\n", "Wi-Fi is enabled"))
    }

    @Test fun wifiDirectAloneIsNotWifi() {
        assertEquals(WifiState.NoHardware, Parsers.wifi("feature:android.hardware.wifi.direct\n", "Wi-Fi is enabled"))
    }

    @Test fun wifiNoHardware() {
        assertEquals(WifiState.NoHardware, Parsers.wifi("feature:android.hardware.touchscreen\n", null))
    }

    @Test fun wifiTimeoutIsUnreadable() {
        val f = "feature:android.hardware.wifi\n"
        assertIs<WifiState.Unreadable>(Parsers.wifi(f, "Wi-Fi is enabled\nDUMP TIMEOUT\n"))
        assertIs<WifiState.Unreadable>(Parsers.wifi(f, null))
    }

    @Test fun wifiMissingStateLineIsUnreadable() {
        assertIs<WifiState.Unreadable>(Parsers.wifi("feature:android.hardware.wifi\n", "something else\n"))
    }

    @Test fun wifiSaversFromCname() {
        val dump = "Wi-Fi is enabled\n  cname=com.x.saver\n  cname=bad name\n  cname=com.y.z\n"
        val r = assertIs<WifiState.Readable>(Parsers.wifi("feature:android.hardware.wifi\r\n", dump))
        assertEquals(setOf("com.x.saver", "com.y.z"), r.savers)
    }

    @Test fun nullSettingIsNull() {
        assertEquals(ParseResult.Ok(null), Parsers.settingValue("null\n"))
        assertEquals(ParseResult.Ok(null), Parsers.settingValue("null\r\n"))
        assertEquals(ParseResult.Ok("abc"), Parsers.settingValue("abc\n"))
    }

    @Test fun blankSettingIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.settingValue(""))
        assertIs<ParseResult.Partial>(Parsers.settingValue("  \n"))
        assertIs<ParseResult.Partial>(Parsers.settingValue("\r\n"))
    }

    @Test fun resolvedHomeTakesLastLine() {
        assertEquals("com.x/.Home", Parsers.resolvedHome("priority=0\ncom.y/.Other\ncom.x/.Home\n\n"))
    }

    @Test fun resolvedHomeGarbageIsNull() {
        assertNull(Parsers.resolvedHome("null\n"))
        assertNull(Parsers.resolvedHome(""))
    }

    @Test fun emptyHomeQueryIsUnreadable() {
        assertIs<ParseResult.Partial>(Parsers.activityPackages(""))
    }

    @Test fun homeQueryWithNoValidPackageIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.activityPackages("    1bad/.A\n    x/.B\n"))
    }

    @Test fun homeAnswererWithDollarClassStillLocked() {
        assertEquals(setOf("com.x", "com.y"), ok(Parsers.activityPackages("    com.x/.A\$B\n    com.y/.C\n")))
    }

    private val tcl = """
        TV Input Manager State:
        UserState (0):
          inputMap: inputId -> TvInputState
            com.tcl.tvinput/.TDTVInputService/HW1413742848: info: TvInputInfo{id=com.tcl.tvinput/.TDTVInputService/HW1413742848, pkg=com.tcl.tvinput, service=com.tcl.tvinput/.TDTVInputService}; state: 0
          packageSet:
            com.tcl.channelplus
            com.tcl.tvinput
          clientStateMap: {}
    """.trimIndent()

    @Test fun tvInputsFromRealTclSample() {
        assertEquals(setOf("com.tcl.tvinput", "com.tcl.channelplus"), ok(Parsers.tvInputPackages(tcl)))
        assertEquals(setOf("com.tcl.tvinput", "com.tcl.channelplus"), ok(Parsers.tvInputPackages(tcl.replace("\n", "\r\n"))))
    }

    @Test fun tvInputsEmptyBlocksIsEmpty() {
        val d = "UserState (0):\n  inputMap: inputId -> TvInputState\n  packageSet:\n  clientStateMap: {}\n"
        assertEquals(emptySet(), ok(Parsers.tvInputPackages(d)))
    }

    @Test fun tvInputsNoInputMapNoPackageSetIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.tvInputPackages(""))
        assertIs<ParseResult.Partial>(Parsers.tvInputPackages("UserState (0):\n  clientStateMap: {}\n"))
    }

    private fun okS(s: String?) = ParseResult.Ok(s)
    private val none = okS(null)
    private val bad = ParseResult.Partial("x")

    @Test fun imeSubtypeSuffixIgnored() {
        assertEquals(
            ParseResult.Ok(setOf("com.a.ime", "com.b.ime")),
            Parsers.imePackages(none, okS("com.a.ime/.S;subtype1:com.b.ime/.T")),
        )
    }

    @Test fun imeRealTclSampleStillParses() {
        val enabled = "com.google.android.tv.remote.service/.ImeBridgeService:" +
            "com.tcl.MultiScreenInteraction_TV/com.tcl.multiscreeninteractiontv.stringinput.SoftKeyboard"
        assertEquals(
            ParseResult.Ok(setOf("com.google.android.tv.remote.service", "com.tcl.MultiScreenInteraction_TV")),
            Parsers.imePackages(none, okS(enabled)),
        )
    }

    @Test fun imeIncludesDefault() {
        assertEquals(ParseResult.Ok(setOf("com.d.ime")), Parsers.imePackages(okS("com.d.ime/.S"), none))
        assertEquals(ParseResult.Ok(emptySet<String>()), Parsers.imePackages(none, okS("")))
    }

    @Test fun imePartialPropagates() {
        assertIs<ParseResult.Partial>(Parsers.imePackages(bad, none))
        assertIs<ParseResult.Partial>(Parsers.imePackages(none, bad))
    }

    @Test fun imeErrorTextIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.imePackages(none, okS("Error: unknown setting")))
    }

    @Test fun imeSecurityExceptionIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.imePackages(okS("java.lang.SecurityException: Permission denial"), none))
    }

    @Test fun a11yDollarComponentPackageLocked() {
        assertEquals(ParseResult.Ok(setOf("a.x", "b.y")), Parsers.a11yPackages(okS("a.x/.X:b.y/.C\$D")))
    }

    @Test fun componentWithoutSlashOrMixedGarbageIsPartial() {
        for (v in listOf("com.foo", "a.x/.X:garbage")) {
            assertIs<ParseResult.Partial>(Parsers.imePackages(okS(v), none))
            assertIs<ParseResult.Partial>(Parsers.imePackages(none, okS(v)))
            assertIs<ParseResult.Partial>(Parsers.a11yPackages(okS(v)))
        }
    }

    @Test fun a11yNullAndEmptyAreEmpty() {
        assertEquals(ParseResult.Ok(emptySet<String>()), Parsers.a11yPackages(none))
        assertEquals(ParseResult.Ok(emptySet<String>()), Parsers.a11yPackages(okS("")))
    }

    @Test fun a11yErrorTextIsPartial() {
        assertIs<ParseResult.Partial>(Parsers.a11yPackages(okS("Error: unknown setting")))
        assertIs<ParseResult.Partial>(Parsers.a11yPackages(bad))
    }

    @Test fun a11yKeepsInvalidElements() {
        assertEquals(listOf("a.x/.X", "garbage"), Parsers.a11yComponents("a.x/.X::garbage:"))
        assertEquals(emptyList(), Parsers.a11yComponents(null))
    }

    @Test fun boundA11yReturnsLabels() {
        val d = "x\n  Bound services:{Service[label=TalkBack, feedbackType[x], capabilities=1]}\n"
        assertEquals(setOf("TalkBack"), Parsers.boundA11y(d))
        assertEquals(emptySet(), Parsers.boundA11y("nothing"))
    }

    @Test fun foregroundFromResumedLine() {
        val d = "  mResumedActivity: ActivityRecord{9916cb3 u0 com.ansub.tvhome/.MainActivity t2202}\n"
        assertEquals("com.ansub.tvhome", Parsers.foregroundPackage(d))
        assertNull(Parsers.foregroundPackage("nothing"))
    }

    @Test fun currentUserParses() {
        assertEquals(0, Parsers.currentUser("0\n"))
        assertEquals(10, Parsers.currentUser(" 10 "))
    }

    @Test fun currentUserGarbageNull() {
        assertNull(Parsers.currentUser(""))
        assertNull(Parsers.currentUser("Error: x"))
        assertNull(Parsers.currentUser("-1"))
    }

    @Test fun intPropAndStringProp() {
        assertEquals(30, Parsers.intProp("30\n"))
        assertNull(Parsers.intProp("abc"))
        assertEquals("x", Parsers.stringProp(" x \n"))
    }
}
