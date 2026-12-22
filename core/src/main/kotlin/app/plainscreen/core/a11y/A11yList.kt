package app.plainscreen.core.a11y

import app.plainscreen.core.names.Names
import app.plainscreen.core.parse.Parsers
import app.plainscreen.core.shell.SettingValue

/** Adds or removes one component in the enabled-accessibility-services list, leaving every other entry untouched. */
object A11yList {
    private fun items(current: String?): List<String> =
        if (current?.trim() == "null") emptyList() else Parsers.a11yComponents(current)

    fun allValid(current: String?): Boolean = items(current).all { Names.isComponent(it) }

    /**
     * The canonical form of a live list: entries trimmed, empty entries dropped, joined with ":"; null when
     * nothing remains (unset, literal "null", or blank). An `accessibility-prior` record must store
     * `normalised(...)` of the read value, never the raw read, so the log codec accepts it.
     */
    fun normalised(current: String?): String? = items(current).takeIf { it.isNotEmpty() }?.joinToString(":")

    /** Appends [comp] unless already present (short or full form); existing order is kept. */
    fun withComponent(current: String?, comp: String): SettingValue {
        val list = checked(current)
        val id = Names.expandComponent(comp)
        return SettingValue.Components(if (list.any { Names.expandComponent(it) == id }) list else list + comp)
    }

    /** Removes [comp] (short or full form); [SettingValue.Delete] when nothing remains. */
    fun withoutComponent(current: String?, comp: String): SettingValue {
        val id = Names.expandComponent(comp)
        val rest = checked(current).filter { Names.expandComponent(it) != id }
        return if (rest.isEmpty()) SettingValue.Delete else SettingValue.Components(rest)
    }

    private fun checked(current: String?): List<String> {
        check(allValid(current)) { "accessibility list contains an invalid entry" }
        return items(current)
    }
}
