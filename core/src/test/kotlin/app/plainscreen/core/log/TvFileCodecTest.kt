package app.plainscreen.core.log

import app.plainscreen.core.device.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class TvFileCodecTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"
    private val gen = "00000000-0000-4000-8000-000000000001"

    private fun file(vararg r: Record, takeover: Boolean = false) =
        TvFile(1, id, DeviceType.GOOGLE_TV, gen, takeover, r.toList())

    private fun json(records: String, tv: String = id, gen: String = this.gen) =
        """{"formatVersion":1,"tvId":"$tv","deviceType":"GOOGLE_TV","generation":"$gen","takeoverDoesntPersist":false,"records":[$records]}"""

    private fun invalid(s: String) = assertIs<Decoded.Invalid>(TvFileCodec.decode(s))

    @Test
    fun roundTripsEveryRecordType() {
        val f = file(
            AccessibilityPrior(0, "a.b/a.C:d.e/d.F", "1"),
            AccessibilityPrior(0, null, null),
            PackageOff(0, "com.tcl.dashboard"),
            LauncherOff(10, "com.x.launcher"),
            HomeSet(0, "com.a.b/.Main", "com.a.b"),
            HomeSet(0, null, null),
            AccessibilityAdded(0, "com.p.q/com.p.q.Svc"),
            LauncherInstalled(0, "app.plainscreen.launcher", 5L),
        )
        assertEquals(Decoded.Ok(f), TvFileCodec.decode(TvFileCodec.encode(f)))
    }

    @Test
    fun goldenJsonExact() {
        val f = file(PackageOff(0, "com.tcl.dashboard"))
        assertEquals(
            json("""{"type":"package-off","user":0,"pkg":"com.tcl.dashboard"}"""),
            TvFileCodec.encode(f),
        )
    }

    @Test
    fun injectedPackageInLogIsRejected() =
        invalid(json("""{"type":"package-off","user":0,"pkg":"com.a; rm -rf /"}"""))
            .let { }

    @Test
    fun badRoleHolderRejected() =
        invalid(json("""{"type":"home-set","user":0,"prevActivity":null,"prevRoleHolder":"x;y"}""")).let { }

    @Test
    fun badEnabledValueRejected() =
        invalid(json("""{"type":"accessibility-prior","user":0,"list":null,"enabled":"2"}""")).let { }

    @Test
    fun negativeUserRejected() =
        invalid(json("""{"type":"package-off","user":-1,"pkg":"com.a.b"}""")).let { }

    @Test
    fun priorListWithDollarRejected() =
        invalid(json("""{"type":"accessibility-prior","user":0,"list":"a.b/a.C${'$'}x","enabled":"1"}""")).let { }

    @Test
    fun shortUuidRejected() {
        invalid(json("", tv = "1-1-1-1-1"))
        invalid(json("", gen = "1-1-1-1-1"))
    }

    @Test
    fun badVersionCodeRejected() =
        invalid(json("""{"type":"launcher-installed","user":0,"pkg":"com.a.b","versionCode":0}""")).let { }

    @Test
    fun unknownKeyRejected() =
        invalid(json("""{"type":"package-off","user":0,"pkg":"com.a.b","x":1}""")).let { }

    @Test
    fun newerFormatReported() {
        assertEquals(
            Decoded.NewerFormat(2),
            TvFileCodec.decode("""{"formatVersion":2,"tvId":"$id","deviceType":"GOOGLE_TV","generation":"$gen","records":[]}"""),
        )
    }

    @Test
    fun newerFormatWithUnknownFieldsReported() {
        assertEquals(Decoded.NewerFormat(2), TvFileCodec.decode("""{"formatVersion":2,"futureThing":{"a":1}}"""))
    }

    @Test
    fun badFormatVersionInvalid() {
        invalid("""{"formatVersion":0,"tvId":"$id"}""")
        invalid("""{"formatVersion":"1","tvId":"$id"}""")
        invalid("""{"formatVersion":1.5}""")
    }

    @Test
    fun missingFormatVersionInvalid() {
        invalid("""{"tvId":"$id","deviceType":"GOOGLE_TV","generation":"$gen","records":[]}""")
    }

    @Test
    fun malformedJsonInvalid() {
        invalid("{not json")
        invalid("[1]")
        invalid("")
    }

    @Test
    fun takeoverMarkSurvivesRoundTrip() {
        val f = file(PackageOff(0, "com.a.b"), takeover = true)
        assertEquals(Decoded.Ok(f), TvFileCodec.decode(TvFileCodec.encode(f)))
    }

    @Test
    fun encodeRejectsWhatDecodeWouldReject() {
        val bad = listOf(
            file(AccessibilityPrior(0, "a.b/.X:", "1")),
            file(AccessibilityPrior(0, " a.b/.X", "1")),
            file(AccessibilityPrior(0, "", "1")),
            file(AccessibilityPrior(0, "a.b/.X", "2")),
            file(PackageOff(0, "com.a; rm -rf /")),
            file(PackageOff(-1, "com.a.b")),
            file(LauncherOff(0, "x")),
            file(LauncherInstalled(0, "com.a.b", 0)),
            file(AccessibilityAdded(0, "com.a.b/.X\$Y")),
            file(HomeSet(0, "nope", null)),
            file(HomeSet(0, null, "x;y")),
            TvFile(1, "bad'id", DeviceType.GOOGLE_TV, gen, false, emptyList()),
            TvFile(1, id.uppercase(), DeviceType.GOOGLE_TV, gen, false, emptyList()),
            TvFile(2, id, DeviceType.GOOGLE_TV, gen, false, emptyList()),
            TvFile(0, id, DeviceType.GOOGLE_TV, gen, false, emptyList()),
        )
        for (f in bad) {
            assertFailsWith<IllegalArgumentException>("encode accepted $f") { TvFileCodec.encode(f) }
        }
    }

    @Test
    fun everythingEncodedDecodes() {
        val every = file(
            AccessibilityPrior(0, "a.b/a.C:d.e/.F", "1"),
            AccessibilityPrior(0, null, null),
            AccessibilityPrior(0, "a.b/.X", "0"),
            PackageOff(0, "com.tcl.dashboard"),
            LauncherOff(10, "com.x.launcher"),
            HomeSet(0, "com.a.b/.Main", "com.a.b"),
            HomeSet(0, null, null),
            AccessibilityAdded(0, "com.p.q/com.p.q.Svc"),
            LauncherInstalled(0, "app.plainscreen.launcher", 5L),
        )
        assertEquals(Decoded.Ok(every), TvFileCodec.decode(TvFileCodec.encode(every)))
        val pkgs = listOf("a.b", "com.Example_1.x9", "org.droidtv.nettvlauncher", "a" + ".b".repeat(100))
        val comps = listOf("a.b/.X", "com.p.q/com.p.q.Svc", "x.y/z.W_1")
        for (type in DeviceType.entries) for (user in listOf(0, 10, 999)) for ((i, p) in pkgs.withIndex()) {
            val c = comps[i % comps.size]
            val f = TvFile(
                1, id, type, gen, i % 2 == 0,
                listOf(
                    AccessibilityPrior(user, comps.take(i % comps.size + 1).joinToString(":"), listOf(null, "0", "1")[i % 3]),
                    PackageOff(user, p), LauncherOff(user, p), HomeSet(user, c, p), AccessibilityAdded(user, c),
                    LauncherInstalled(user, p, (i + 1).toLong()),
                ),
            )
            assertEquals(Decoded.Ok(f), TvFileCodec.decode(TvFileCodec.encode(f)))
        }
    }
}
