package app.plainscreen.core

object Timing {
    const val BATCH_MAX = 5
    const val BATCH_SETTLE_S = 15
    const val HOME_SETTLE_S = 30
    const val STABILITY_WINDOW_S = 60
    const val RECONNECT_TIMEOUT_S = 240
    const val REBOOT_FIRE_TIMEOUT_S = 5
    const val CALL_TIMEOUT_S = 30
}

object Limits {
    const val MIN_SDK = 24
}
