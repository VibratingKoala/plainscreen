package app.plainscreen.core.log

import app.plainscreen.core.device.DeviceType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One reversible change made to a TV, as recorded in the on-TV log. */
@Serializable
sealed interface Record {
    val user: Int
}

@Serializable
@SerialName("accessibility-prior")
data class AccessibilityPrior(override val user: Int, val list: String?, val enabled: String?) : Record

@Serializable
@SerialName("package-off")
data class PackageOff(override val user: Int, val pkg: String) : Record

@Serializable
@SerialName("launcher-off")
data class LauncherOff(override val user: Int, val pkg: String) : Record

@Serializable
@SerialName("home-set")
data class HomeSet(override val user: Int, val prevActivity: String?, val prevRoleHolder: String?) : Record

@Serializable
@SerialName("accessibility-added")
data class AccessibilityAdded(override val user: Int, val component: String) : Record

@Serializable
@SerialName("launcher-installed")
data class LauncherInstalled(override val user: Int, val pkg: String, val versionCode: Long) : Record

@Serializable
data class TvFile(
    val formatVersion: Int,
    val tvId: String,
    val deviceType: DeviceType,
    val generation: String,
    val takeoverDoesntPersist: Boolean = false,
    val records: List<Record>,
)
