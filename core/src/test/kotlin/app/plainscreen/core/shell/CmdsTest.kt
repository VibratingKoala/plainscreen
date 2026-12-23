package app.plainscreen.core.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CmdsTest {
    private val u = UserId(10)
    private val home = "-a android.intent.action.MAIN -c android.intent.category.HOME"

    @Test fun readTvLogText() = assertEquals("cat /data/local/tmp/plainscreen.json", Cmds.readTvLog().text)

    @Test fun probeText() = assertEquals("echo plainscreen-ok", Cmds.probe().text)

    @Test fun listPackagesText() = assertEquals("pm list packages --user 10", Cmds.listPackages(u).text)
    @Test fun listDisabledText() = assertEquals("pm list packages -d --user 10", Cmds.listDisabled(u).text)
    @Test fun listUserInstalledText() = assertEquals("pm list packages -3 --user 10", Cmds.listUserInstalled(u).text)
    @Test fun dumpPackagesText() = assertEquals("dumpsys package", Cmds.dumpPackages().text)
    @Test fun featuresText() = assertEquals("pm list features", Cmds.features().text)
    @Test fun dumpWifiText() = assertEquals("dumpsys wifi", Cmds.dumpWifi().text)
    @Test fun homeAnswerersText() =
        assertEquals("cmd package query-activities --brief --user 10 $home", Cmds.homeAnswerers(u).text)
    @Test fun leanbackAppsText() = assertEquals(
        "cmd package query-activities --brief --user 10 -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER",
        Cmds.leanbackApps(u).text,
    )
    @Test fun resolveHomeText() =
        assertEquals("cmd package resolve-activity --brief --user 10 $home", Cmds.resolveHome(u).text)
    @Test fun dumpTvInputsText() = assertEquals("dumpsys tv_input", Cmds.dumpTvInputs().text)
    @Test fun dumpA11yText() = assertEquals("dumpsys accessibility", Cmds.dumpA11y().text)
    @Test fun currentUserText() = assertEquals("am get-current-user", Cmds.currentUser().text)
    @Test fun getpropText() {
        assertEquals("getprop ro.build.version.sdk", Cmds.getprop(Prop.SDK).text)
        assertEquals("getprop ro.build.version.fireos", Cmds.getprop(Prop.FIREOS).text)
        assertEquals("getprop ro.serialno", Cmds.getprop(Prop.SERIAL).text)
        assertEquals("getprop ro.product.model", Cmds.getprop(Prop.MODEL).text)
        assertEquals("getprop sys.boot_completed", Cmds.getprop(Prop.BOOT_COMPLETED).text)
    }
    @Test fun bootIdText() = assertEquals("cat /proc/sys/kernel/random/boot_id", Cmds.bootId().text)
    @Test fun settingsGetText() =
        assertEquals("settings --user 10 get secure default_input_method", Cmds.settingsGet(u, SecureKey.DEFAULT_IME).text)
    @Test fun settingsPutDeleteText() = assertEquals(
        "settings --user 10 delete secure enabled_input_methods",
        Cmds.settingsPut(u, SecureKey.ENABLED_IMES, SettingValue.Delete).text,
    )
    @Test fun settingsPutComponentsText() = assertEquals(
        "settings --user 10 put secure enabled_accessibility_services 'a.b/.X'",
        Cmds.settingsPut(u, SecureKey.ENABLED_A11Y_SERVICES, SettingValue.Components(listOf("a.b/.X"))).text,
    )
    @Test fun disableText() = assertEquals("pm disable-user --user 10 'com.foo.bar'", Cmds.disable(u, "com.foo.bar").text)
    @Test fun enableText() = assertEquals("pm enable --user 10 'com.foo.bar'", Cmds.enable(u, "com.foo.bar").text)
    @Test fun pressHomeText() = assertEquals("input keyevent KEYCODE_HOME", Cmds.pressHome().text)
    @Test fun foregroundText() = assertEquals("dumpsys activity activities", Cmds.foreground().text)
    @Test fun rebootText() = assertEquals("reboot", Cmds.reboot().text)
    @Test fun startActivityText() = assertEquals("am start --user 10 -n 'a.b/.X'", Cmds.startActivity(u, "a.b/.X").text)
    @Test fun setHomeActivityText() =
        assertEquals("cmd package set-home-activity --user 10 'a.b/.X'", Cmds.setHomeActivity(u, "a.b/.X").text)
    @Test fun addHomeRoleText() = assertEquals(
        "cmd role add-role-holder --user 10 android.app.role.HOME 'com.foo.bar'",
        Cmds.addHomeRole(u, "com.foo.bar").text,
    )
    @Test fun allowLauncherxListenerText() = assertEquals(
        "cmd notification allow_listener com.google.android.apps.tv.launcherx/.coreservices.notificationlistener.TvNotificationListenerService 10",
        Cmds.allowLauncherxListener(u).text,
    )
    @Test fun a11yRetoggleText() {
        val s = "settings --user 10"
        assertEquals(
            "a=\$($s get secure enabled_accessibility_services); [ \"\$a\" = null ] && a=; " +
                "$s put secure enabled_accessibility_services ''; $s put secure accessibility_enabled 0; sleep 1; " +
                "$s put secure enabled_accessibility_services \"\$a\"; $s put secure accessibility_enabled 1",
            Cmds.a11yRetoggle(u).text,
        )
    }

    @Test fun retoggleHandlesLiteralNull() = assertTrue(Cmds.a11yRetoggle(u).text.contains("[ \"\$a\" = null ] && a="))

    @Test fun disableRejectsInjection() {
        assertFailsWith<IllegalArgumentException> { Cmds.disable(u, "com.foo.bar'; reboot; '") }
        assertFailsWith<IllegalArgumentException> { Cmds.enable(u, "\$(reboot)") }
        assertFailsWith<IllegalArgumentException> { Cmds.startActivity(u, "a.b;reboot") }
    }

    @Test fun userIdMustBeNonNegative() {
        assertFailsWith<IllegalArgumentException> { UserId(-1) }
    }

    @Test fun componentsListValidatesEachAndQuotesWhole() = assertEquals(
        "settings --user 10 put secure enabled_accessibility_services 'a.b/.X:c.d/.Y'",
        Cmds.settingsPut(u, SecureKey.ENABLED_A11Y_SERVICES, SettingValue.Components(listOf("a.b/.X", "c.d/.Y"))).text,
    )

    @Test fun componentsListRejectsDollarElement() {
        assertFailsWith<IllegalArgumentException> {
            Cmds.settingsPut(u, SecureKey.ENABLED_A11Y_SERVICES, SettingValue.Components(listOf("a.b/.X", "\$(reboot)")))
        }
    }

    @Test fun componentsListRejectsEmpty() {
        assertFailsWith<IllegalArgumentException> {
            Cmds.settingsPut(u, SecureKey.ENABLED_A11Y_SERVICES, SettingValue.Components(emptyList()))
        }
    }

    @Test fun flagEmitsOneOrZero() {
        assertEquals("settings --user 10 put secure accessibility_enabled 1",
            Cmds.settingsPut(u, SecureKey.A11Y_ENABLED, SettingValue.Flag(true)).text)
        assertEquals("settings --user 10 put secure accessibility_enabled 0",
            Cmds.settingsPut(u, SecureKey.A11Y_ENABLED, SettingValue.Flag(false)).text)
    }
}
