package app.plainscreen.core.parse

import app.plainscreen.core.names.Names

/** Parsers for TV command output. Anything feeding a lock fails closed: unreadable means Partial/Unreadable. */
object Parsers {
    private fun norm(s: String): String = s.replace("\r\n", "\n")
    private fun lines(s: String): List<String> = norm(s).split('\n')

    fun packageList(out: String, requireMarker: Boolean): ParseResult<PackageList> {
        val names = lines(out).map { it.trim() }.filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
        if (names.isEmpty() && requireMarker) return ParseResult.Partial("no package: lines")
        val (valid, invalid) = names.partition { Names.isPackage(it) }
        return ParseResult.Ok(PackageList(valid.toSet(), invalid.toSet()))
    }

    private val PKG_FLAGS = Regex("pkgFlags=\\[([^\\]]*)]")

    /**
     * Flags per package from `dumpsys package`. Only the first `pkgFlags=` line of each `Package [` record counts.
     * A package listed in several records gets the union of all its records' flags (PERSISTENT wins if any record
     * has it). An empty `pkgFlags=[ ]` contributes nothing, and a package with no non-empty flags gets no entry,
     * so the classifier locks it as unreadable.
     */
    fun packageFlags(dump: String): ParseResult<Map<String, Set<String>>> {
        val result = LinkedHashMap<String, Set<String>>()
        var current: String? = null
        var seenFlags = false
        var sawPackage = false
        for (raw in lines(dump)) {
            val line = raw.trim()
            if (line.startsWith("Package [")) {
                sawPackage = true
                current = line.substringAfter("Package [").substringBefore(']')
                seenFlags = false
            } else if (current != null && !seenFlags) {
                val m = PKG_FLAGS.find(line) ?: continue
                seenFlags = true
                val flags = m.groupValues[1].trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()
                if (flags.isNotEmpty()) result[current] = result[current].orEmpty() + flags
            }
        }
        return if (sawPackage) ParseResult.Ok(result) else ParseResult.Partial("no Package [ line")
    }

    private val CNAME = Regex("cname=([A-Za-z0-9_.]+)")
    private val WIFI_STATE = Regex("^Wi-Fi is ", RegexOption.MULTILINE)

    fun wifi(features: String, dumpWifi: String?): WifiState {
        val feat = lines(features).map { it.trim() }.filter { it.startsWith("feature:") }
        if (feat.isEmpty()) return WifiState.Unreadable("no feature: lines")
        if ("feature:android.hardware.wifi" !in feat) return WifiState.NoHardware
        if (dumpWifi == null) return WifiState.Unreadable("no wifi dump")
        val d = norm(dumpWifi)
        if ("DUMP TIMEOUT" in d) return WifiState.Unreadable("wifi dump timed out")
        if (!WIFI_STATE.containsMatchIn(d)) return WifiState.Unreadable("no Wi-Fi state line")
        val savers = CNAME.findAll(d).map { it.groupValues[1] }.filter { Names.isPackage(it) }.toSet()
        return WifiState.Readable(savers)
    }

    /**
     * A `settings get` read. The literal `null` means the setting is unset ([ParseResult.Ok] of null); empty or
     * blank output means the read failed ([ParseResult.Partial]) and must never be taken as "unset".
     */
    fun settingValue(out: String): ParseResult<String?> {
        val t = norm(out).trim()
        return when {
            t.isEmpty() -> ParseResult.Partial("empty setting read")
            t == "null" -> ParseResult.Ok(null)
            else -> ParseResult.Ok(t)
        }
    }

    fun resolvedHome(out: String): String? =
        lines(out).map { it.trim() }.lastOrNull { it.isNotEmpty() }?.takeIf { Names.isComponent(it) }

    fun activityPackages(out: String): ParseResult<Set<String>> {
        val pkgs = lines(out).map { it.trim() }.filter { '/' in it }.mapNotNull { Names.packageOf(it) }.toSet()
        return if (pkgs.isEmpty()) ParseResult.Partial("no activity packages") else ParseResult.Ok(pkgs)
    }

    private val INFO_PKG = Regex("TvInputInfo\\{[^}]*?\\bpkg=([^,\\s}]+)")

    fun tvInputPackages(dump: String): ParseResult<Set<String>> {
        val ls = lines(dump)
        var hasInputMap = false
        var hasPackageSet = false
        val out = LinkedHashSet<String>()
        var setIndent = -1
        for (raw in ls) {
            val line = raw.trim()
            val indent = raw.length - raw.trimStart().length
            if (setIndent >= 0) {
                if (line.isEmpty()) continue
                if (indent > setIndent) {
                    Names.packageOf(line)?.let { out += it }
                    continue
                }
                setIndent = -1
            }
            if (line.startsWith("inputMap:")) hasInputMap = true
            if (line.startsWith("packageSet:")) {
                hasPackageSet = true
                setIndent = indent
                continue
            }
            INFO_PKG.findAll(raw).forEach { m -> Names.packageOf(m.groupValues[1])?.let { out += it } }
        }
        return if (!hasInputMap && !hasPackageSet) ParseResult.Partial("no inputMap or packageSet") else ParseResult.Ok(out)
    }

    /** Fail closed: a Partial input, or any element that is not a package/component, makes the result Partial. */
    private fun componentPackages(value: ParseResult<String?>): ParseResult<Set<String>> {
        val text = when (value) {
            is ParseResult.Partial -> return value
            is ParseResult.Ok -> value.value
        }
        val out = mutableSetOf<String>()
        for (e in a11yComponents(text)) {
            val pkg = Names.packageOf(e)
            if (pkg == null || '/' !in e) return ParseResult.Partial("unreadable setting")
            out += pkg
        }
        return ParseResult.Ok(out)
    }

    fun imePackages(defaultIme: ParseResult<String?>, enabledImes: ParseResult<String?>): ParseResult<Set<String>> {
        val d = componentPackages(defaultIme)
        if (d is ParseResult.Partial) return d
        val e = componentPackages(enabledImes)
        if (e is ParseResult.Partial) return e
        return ParseResult.Ok((d as ParseResult.Ok).value + (e as ParseResult.Ok).value)
    }

    fun a11yComponents(value: String?): List<String> =
        value?.let { norm(it).trim().split(':').map { s -> s.trim() }.filter { s -> s.isNotEmpty() } } ?: emptyList()

    fun a11yPackages(value: ParseResult<String?>): ParseResult<Set<String>> = componentPackages(value)

    private val LABEL = Regex("label=([^,\\]]+)")

    fun boundA11y(dump: String): Set<String> {
        val line = lines(dump).firstOrNull { "Bound services:{" in it } ?: return emptySet()
        return LABEL.findAll(line).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toSet()
    }

    private val RESUMED = Regex("u\\d+ ([^/\\s]+)/")

    fun foregroundPackage(dump: String): String? {
        val line = lines(dump).firstOrNull { "topResumedActivity" in it || "mResumedActivity" in it } ?: return null
        return RESUMED.find(line)?.groupValues?.get(1)?.takeIf { Names.isPackage(it) }
    }

    fun currentUser(out: String): Int? {
        val t = norm(out).trim()
        return if (t.isNotEmpty() && t.all { it in '0'..'9' }) t.toIntOrNull() else null
    }

    fun intProp(out: String): Int? = norm(out).trim().toIntOrNull()

    fun stringProp(out: String): String = norm(out).trim()
}
