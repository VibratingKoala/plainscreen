package app.plainscreen.core.log

import app.plainscreen.core.device.DeviceType
import kotlin.test.Test
import kotlin.test.assertEquals

class MergeTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"
    private val gen1 = "00000000-0000-4000-8000-000000000001"
    private val gen2 = "00000000-0000-4000-8000-000000000002"

    private val a = PackageOff(0, "com.a.app")
    private val b = PackageOff(0, "com.b.app")
    private val c = LauncherOff(0, "com.c.app")

    private val otherId = "223e4567-e89b-12d3-a456-426614174999"

    private fun file(gen: String, vararg r: Record, tvId: String = id) =
        TvFile(1, tvId, DeviceType.GOOGLE_TV, gen, false, r.toList())

    @Test
    fun sameGenerationUnion() {
        val r = Merge.forUndo(file(gen1, a, b), file(gen1, b, c, a))
        assertEquals(listOf<Record>(a, b, c), r.records)
        assertEquals(false, r.needsUserConfirm)
        assertEquals(0, r.discardedFromComputer)
    }

    @Test
    fun differentGenerationComputerRecordsDiscarded() {
        val r = Merge.forUndo(file(gen1, a), file(gen2, b, c))
        assertEquals(listOf<Record>(a), r.records)
        assertEquals(false, r.needsUserConfirm)
        assertEquals(2, r.discardedFromComputer)
    }

    @Test
    fun tvOnly() {
        val r = Merge.forUndo(file(gen1, a, b), null)
        assertEquals(listOf<Record>(a, b), r.records)
        assertEquals(false, r.needsUserConfirm)
        assertEquals(0, r.discardedFromComputer)
    }

    @Test
    fun computerOnlyUndoNeedsConfirm() {
        val r = Merge.forUndo(null, file(gen1, a))
        assertEquals(listOf<Record>(a), r.records)
        assertEquals(true, r.needsUserConfirm)
    }

    @Test
    fun computerOnlyRescueSerialMatchNoConfirm() {
        val r = Merge.forRescue(null, file(gen1, a), serialMatches = true)
        assertEquals(listOf<Record>(a), r.records)
        assertEquals(false, r.needsUserConfirm)
    }

    @Test
    fun computerOnlyRescueSerialMismatchConfirm() {
        val r = Merge.forRescue(null, file(gen1, a), serialMatches = false)
        assertEquals(listOf<Record>(a), r.records)
        assertEquals(true, r.needsUserConfirm)
    }

    @Test
    fun bothMissingEmpty() {
        assertEquals(MergeResult(emptyList(), false, 0), Merge.forUndo(null, null))
        assertEquals(MergeResult(emptyList(), false, 0), Merge.forRescue(null, null, true))
    }

    @Test
    fun differentTvIdComputerRecordsDiscarded() {
        val tv = file(gen1, a)
        val other = file(gen1, b, c, tvId = otherId)
        assertEquals(MergeResult(listOf(a), false, 2), Merge.forUndo(tv, other))
        assertEquals(MergeResult(listOf(a), false, 2), Merge.forRescue(tv, other, serialMatches = true))
    }
}
