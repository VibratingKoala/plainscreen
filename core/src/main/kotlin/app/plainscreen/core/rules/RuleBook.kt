package app.plainscreen.core.rules

import app.plainscreen.core.names.Names
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

enum class RuleList { NEVER, KEEP, SAFE }

@Serializable
data class RuleEntry(val pkg: String, val list: RuleList, val name: String, val reason: String, val source: String)

@Serializable
private data class RuleFile(val version: Int, val entries: List<RuleEntry>)

/** Which TV apps are never to be touched, to keep, or safe to switch off. A package may be in two lists. */
class RuleBook(val entries: List<RuleEntry>) {
    private val byPkg: Map<String, List<RuleEntry>> = entries.groupBy { it.pkg }

    fun listsFor(pkg: String): Set<RuleList> = byPkg[pkg].orEmpty().map { it.list }.toSet()

    fun entry(pkg: String, list: RuleList): RuleEntry? = byPkg[pkg].orEmpty().firstOrNull { it.list == list }

    companion object {
        private const val RESOURCE = "/app/plainscreen/core/rules/packages.json"

        fun load(json: String): RuleBook {
            val file = try {
                Json.decodeFromString<RuleFile>(json)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("invalid rule book", e)
            }
            require(file.version == 1) { "unsupported rule book version" }
            for (e in file.entries) require(Names.isPackage(e.pkg)) { "invalid package name in rule book" }
            return RuleBook(file.entries)
        }

        fun bundled(): RuleBook {
            val stream = RuleBook::class.java.getResourceAsStream(RESOURCE)
                ?: throw IllegalStateException("rule book resource missing")
            return load(stream.use { it.readBytes().toString(Charsets.UTF_8) })
        }
    }
}
