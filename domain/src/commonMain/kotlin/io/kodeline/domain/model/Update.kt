package io.kodeline.domain.model

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.domain.error.ValidationError
import kotlin.jvm.JvmInline

// The app's version as its installers carry it: X.Y.Z, numeric, compared part by part.
@JvmInline
value class AppVersion private constructor(val value: String) : Comparable<AppVersion> {
    private val parts: List<Int> get() = value.split('.').map(String::toInt)

    override fun compareTo(other: AppVersion): Int =
        parts.zip(other.parts).map { (mine, theirs) -> mine.compareTo(theirs) }.firstOrNull { it != 0 } ?: 0

    override fun toString(): String = value

    companion object {
        private val FORMAT = Regex("""^\d{1,9}\.\d{1,9}\.\d{1,9}$""")

        fun of(raw: String): Either<ValidationError, AppVersion> = either {
            val version = raw.trim().removePrefix("v")
            ensure(FORMAT.matches(version)) { ValidationError.InvalidFormat("version", raw.trim()) }
            AppVersion(version.split('.').joinToString(".") { it.toInt().toString() })
        }
    }
}

// The systems the Kodeline server publishes an installer for.
enum class DesktopPlatform { MacOs, Windows, Linux }

// The newest version the server offers for this platform. downloadUrl is on the same Kodeline
// server; sha256 (lowercase hex) and signature (Ed25519 over the sha256 text, base64) are how the
// downloaded installer is told apart from anything else.
data class AvailableUpdate(
    val version: AppVersion,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val signature: String,
) {
    val fileName: String get() = downloadUrl.substringAfterLast('/')
}

// The newest version found and, once downloaded and verified, where its installer is.
data class PendingUpdate(val update: AvailableUpdate, val installer: String? = null) {
    val version: AppVersion get() = update.version
    val ready: Boolean get() = installer != null

    fun downloadedTo(path: String): PendingUpdate = copy(installer = path)
}

// Off by default: with it off a new version is only announced, with its download link.
data class UpdateSettings(val autoInstall: Boolean = false)
