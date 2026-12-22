package app.plainscreen.core.log

data class MergeResult(
    val records: List<Record>,
    val needsUserConfirm: Boolean,
    val discardedFromComputer: Int,
)

/**
 * Merges the TV's log copy with the computer's. A computer copy from a different generation is stale
 * (the log was reset since) and is never merged in, so undone records cannot be resurrected. A computer copy
 * for a different tvId (another TV) is discarded the same way.
 */
object Merge {
    fun forUndo(tv: TvFile?, computer: TvFile?): MergeResult = merge(tv, computer) { true }

    fun forRescue(tv: TvFile?, computer: TvFile?, serialMatches: Boolean): MergeResult =
        merge(tv, computer) { !serialMatches }

    private fun merge(tv: TvFile?, computer: TvFile?, computerOnlyConfirm: () -> Boolean): MergeResult = when {
        tv == null && computer == null -> MergeResult(emptyList(), false, 0)
        computer == null -> MergeResult(tv!!.records, false, 0)
        tv == null -> MergeResult(computer.records, computerOnlyConfirm(), 0)
        tv.tvId != computer.tvId || tv.generation != computer.generation ->
            MergeResult(tv.records, false, computer.records.size)
        else -> MergeResult((tv.records + computer.records).distinct(), false, 0)
    }
}
