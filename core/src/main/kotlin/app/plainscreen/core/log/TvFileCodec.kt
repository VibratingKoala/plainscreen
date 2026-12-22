package app.plainscreen.core.log

import app.plainscreen.core.names.Names
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

sealed interface Decoded {
    data class Ok(val file: TvFile) : Decoded
    data class NewerFormat(val version: Int) : Decoded
    data class Invalid(val reason: String) : Decoded
}

/** Codec for the on-TV log file. The file is untrusted input: [decode] validates everything before returning it. */
object TvFileCodec {
    const val FORMAT = 1

    private val json = Json {
        classDiscriminator = "type"
        encodeDefaults = true
        ignoreUnknownKeys = false
        explicitNulls = true
    }

    private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    /**
     * Encodes [f] for writing to the TV. Runs the same validation as [decode] first, so nothing is ever written
     * that a later read would reject. Throws IllegalArgumentException on an invalid file.
     */
    fun encode(f: TvFile): String {
        require(f.formatVersion == FORMAT) { "unsupported formatVersion" }
        validate(f)?.let { throw IllegalArgumentException(it) }
        return json.encodeToString(TvFile.serializer(), f)
    }

    fun decode(s: String): Decoded {
        val obj = try {
            json.parseToJsonElement(s) as? JsonObject ?: return Decoded.Invalid("not a JSON object")
        } catch (e: SerializationException) {
            return Decoded.Invalid("malformed JSON")
        } catch (e: IllegalArgumentException) {
            return Decoded.Invalid("malformed JSON")
        }
        val fv = obj["formatVersion"] as? JsonPrimitive
        val version = if (fv == null || fv.isString) null else fv.intOrNull
        if (version == null || version < 1) return Decoded.Invalid("missing or invalid formatVersion")
        if (version > FORMAT) return Decoded.NewerFormat(version)

        val file = try {
            json.decodeFromJsonElement(TvFile.serializer(), obj)
        } catch (e: SerializationException) {
            return Decoded.Invalid("invalid structure")
        } catch (e: IllegalArgumentException) {
            return Decoded.Invalid("invalid structure")
        }
        validate(file)?.let { return Decoded.Invalid(it) }
        return Decoded.Ok(file)
    }

    private fun validate(f: TvFile): String? {
        if (!UUID_RE.matches(f.tvId)) return "bad tvId"
        if (!UUID_RE.matches(f.generation)) return "bad generation"
        for (r in f.records) {
            if (r.user < 0) return "negative user"
            val bad = when (r) {
                is PackageOff -> !Names.isPackage(r.pkg)
                is LauncherOff -> !Names.isPackage(r.pkg)
                is LauncherInstalled -> !Names.isPackage(r.pkg) || r.versionCode < 1
                is AccessibilityAdded -> !Names.isComponent(r.component)
                is HomeSet -> (r.prevActivity != null && !Names.isComponent(r.prevActivity)) ||
                    (r.prevRoleHolder != null && !Names.isPackage(r.prevRoleHolder))
                is AccessibilityPrior -> (r.list != null && !r.list.split(':').all(Names::isComponent)) ||
                    (r.enabled != null && r.enabled != "0" && r.enabled != "1")
            }
            if (bad) return "invalid record"
        }
        return null
    }
}
