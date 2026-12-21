package app.plainscreen.core.device

import app.plainscreen.core.Limits

enum class RefusedReason { ANDROID_TOO_OLD, FIRE_OS, NOT_A_TV, UNREADABLE }

sealed interface DeviceCheck {
    data class Supported(val type: DeviceType) : DeviceCheck
    data class Refused(val reason: RefusedReason) : DeviceCheck
}

private const val FIRE_TV_LAUNCHER = "com.amazon.tv.launcher"
private const val GOOGLE_TV_LAUNCHER = "com.google.android.apps.tv.launcherx"
private const val EXCLUDED_LEANBACK = "com.ansub.tvhome"

fun detectDevice(
    sdk: Int?,
    fireos: String,
    packages: Set<String>,
    leanbackPackages: Set<String>?,
    ourPackages: Set<String>,
): DeviceCheck {
    if (sdk == null || leanbackPackages == null) return DeviceCheck.Refused(RefusedReason.UNREADABLE)
    if (sdk < Limits.MIN_SDK) return DeviceCheck.Refused(RefusedReason.ANDROID_TOO_OLD)
    if (fireos.isNotBlank() || FIRE_TV_LAUNCHER in packages) return DeviceCheck.Refused(RefusedReason.FIRE_OS)
    if (GOOGLE_TV_LAUNCHER in packages) return DeviceCheck.Supported(DeviceType.GOOGLE_TV)
    if ((leanbackPackages - ourPackages - EXCLUDED_LEANBACK).isNotEmpty()) {
        return DeviceCheck.Supported(DeviceType.ANDROID_TV)
    }
    return DeviceCheck.Refused(RefusedReason.NOT_A_TV)
}
