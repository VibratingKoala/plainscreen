package app.plainscreen.core.names

/** Validation and quoting of package/component names. Every shell token sent to a TV passes through here. */
object Names {
    const val MAX_LEN = 255

    private const val PKG = "[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+"
    private val PACKAGE = Regex(PKG)
    private val COMPONENT = Regex("$PKG/[A-Za-z0-9_.]+")

    /** Lowercase UUID (tvId, generation). Use with [Regex.matches] (whole string). Shared by the log codec and Rescue. */
    internal val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun isPackage(s: String): Boolean = s.length <= MAX_LEN && PACKAGE.matches(s)

    fun isComponent(s: String): Boolean = s.length <= MAX_LEN && COMPONENT.matches(s)

    /** "p/.C" becomes "p/p.C"; other valid components are returned unchanged. */
    fun expandComponent(s: String): String {
        require(isComponent(s)) { "not a component" }
        val pkg = s.substringBefore('/')
        val cls = s.substringAfter('/')
        return if (cls.startsWith(".")) "$pkg/$pkg$cls" else s
    }

    /** Package part only; the class part is deliberately not validated. */
    fun packageOf(s: String): String? {
        val pkg = s.substringBefore(';').substringBefore('/')
        return pkg.takeIf { isPackage(it) }
    }

    fun quote(token: String): String {
        require(isPackage(token) || isComponent(token)) { "invalid token" }
        return "'$token'"
    }
}
