package app.plainscreen.core.shell

import app.plainscreen.core.names.Names

@JvmInline
value class UserId(val id: Int) {
    init {
        require(id >= 0) { "user id must be non-negative" }
    }
}

/** A shell command ready to send to a TV. Only [Cmds] constructs these. */
class Cmd internal constructor(val text: String)

enum class Prop(val key: String) {
    SDK("ro.build.version.sdk"),
    FIREOS("ro.build.version.fireos"),
    SERIAL("ro.serialno"),
    MODEL("ro.product.model"),
    BOOT_COMPLETED("sys.boot_completed"),
}

enum class SecureKey(val key: String) {
    ENABLED_A11Y_SERVICES("enabled_accessibility_services"),
    A11Y_ENABLED("accessibility_enabled"),
    DEFAULT_IME("default_input_method"),
    ENABLED_IMES("enabled_input_methods"),
}

sealed interface SettingValue {
    data object Delete : SettingValue
    data class Flag(val on: Boolean) : SettingValue
    data class Components(val list: List<String>) : SettingValue
}

/** Where Plainscreen's state file lives on the TV. */
object TvLog {
    const val PATH = "/data/local/tmp/plainscreen.json"
}

/** The only place shell commands are built. Only validated tokens and [UserId] values are interpolated. */
object Cmds {
    fun readTvLog(): Cmd = Cmd("cat ${TvLog.PATH}")

    fun probe(): Cmd = Cmd("echo plainscreen-ok")

    private const val PM_LIST = "pm list packages"
    private const val QUERY = "cmd package query-activities --brief --user"
    private const val RESOLVE = "cmd package resolve-activity --brief --user"
    private const val MAIN = "-a android.intent.action.MAIN"
    private const val CAT_HOME = "-c android.intent.category.HOME"
    private const val CAT_LEANBACK = "-c android.intent.category.LEANBACK_LAUNCHER"
    private const val LAUNCHERX_LISTENER =
        "com.google.android.apps.tv.launcherx/.coreservices.notificationlistener.TvNotificationListenerService"
    private const val A11Y_SERVICES = "enabled_accessibility_services"
    private const val A11Y_ENABLED = "accessibility_enabled"

    fun listPackages(u: UserId) = Cmd("$PM_LIST --user ${u.id}")
    fun listDisabled(u: UserId) = Cmd("$PM_LIST -d --user ${u.id}")
    fun listUserInstalled(u: UserId) = Cmd("$PM_LIST -3 --user ${u.id}")
    fun dumpPackages() = Cmd("dumpsys package")
    fun features() = Cmd("pm list features")
    fun dumpWifi() = Cmd("dumpsys wifi")
    fun homeAnswerers(u: UserId) = Cmd("$QUERY ${u.id} $MAIN $CAT_HOME")
    fun leanbackApps(u: UserId) = Cmd("$QUERY ${u.id} $MAIN $CAT_LEANBACK")
    fun resolveHome(u: UserId) = Cmd("$RESOLVE ${u.id} $MAIN $CAT_HOME")
    fun dumpTvInputs() = Cmd("dumpsys tv_input")
    fun dumpA11y() = Cmd("dumpsys accessibility")
    fun currentUser() = Cmd("am get-current-user")
    fun getprop(p: Prop) = Cmd("getprop ${p.key}")
    fun bootId() = Cmd("cat /proc/sys/kernel/random/boot_id")
    fun settingsGet(u: UserId, k: SecureKey) = Cmd("settings --user ${u.id} get secure ${k.key}")

    fun settingsPut(u: UserId, k: SecureKey, v: SettingValue): Cmd = when (v) {
        SettingValue.Delete -> Cmd("settings --user ${u.id} delete secure ${k.key}")
        is SettingValue.Flag -> Cmd("settings --user ${u.id} put secure ${k.key} ${if (v.on) 1 else 0}")
        is SettingValue.Components -> Cmd("settings --user ${u.id} put secure ${k.key} ${quoteComponents(v.list)}")
    }

    fun disable(u: UserId, pkg: String) = Cmd("pm disable-user --user ${u.id} ${Names.quote(pkg)}")
    fun enable(u: UserId, pkg: String) = Cmd("pm enable --user ${u.id} ${Names.quote(pkg)}")
    fun pressHome() = Cmd("input keyevent KEYCODE_HOME")
    fun foreground() = Cmd("dumpsys activity activities")
    fun reboot() = Cmd("reboot")
    fun startActivity(u: UserId, comp: String) = Cmd("am start --user ${u.id} -n ${Names.quote(comp)}")
    fun setHomeActivity(u: UserId, comp: String) =
        Cmd("cmd package set-home-activity --user ${u.id} ${Names.quote(comp)}")
    fun addHomeRole(u: UserId, pkg: String) =
        Cmd("cmd role add-role-holder --user ${u.id} android.app.role.HOME ${Names.quote(pkg)}")
    fun allowLauncherxListener(u: UserId) = Cmd("cmd notification allow_listener $LAUNCHERX_LISTENER ${u.id}")

    fun a11yRetoggle(u: UserId): Cmd {
        val s = "settings --user ${u.id}"
        return Cmd(
            "a=\$($s get secure $A11Y_SERVICES); [ \"\$a\" = null ] && a=; " +
                "$s put secure $A11Y_SERVICES ''; $s put secure $A11Y_ENABLED 0; sleep 1; " +
                "$s put secure $A11Y_SERVICES \"\$a\"; $s put secure $A11Y_ENABLED 1",
        )
    }

    /** Each element must be a valid component (the regex excludes quotes), so quoting the joined list is safe. */
    private fun quoteComponents(list: List<String>): String {
        require(list.isNotEmpty()) { "component list must not be empty" }
        require(list.all { Names.isComponent(it) }) { "invalid component" }
        return "'${list.joinToString(":")}'"
    }
}
