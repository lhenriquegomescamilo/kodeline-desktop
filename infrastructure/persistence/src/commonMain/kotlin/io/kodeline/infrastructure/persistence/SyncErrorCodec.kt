package io.kodeline.infrastructure.persistence

import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.SourceSystem
import kotlin.time.Duration

// Round-trips a SyncError through one text column: `branch|leaf|field|field...` with `\` escapes.
// Exhaustive on both sides, so a new error branch fails to compile here before it fails at runtime.
object SyncErrorCodec {
    fun encode(error: SyncError): String = when (error) {
        is SyncError.SourceControl -> join("SourceControl", sourceControl(error.error))
        is SyncError.IssueTracker -> join("IssueTracker", issueTracker(error.error))
        is SyncError.Persistence -> join(
            "Persistence",
            when (val e = error.error) {
                is PersistenceError.Storage -> listOf("Storage", e.cause)
                is PersistenceError.NotFound -> listOf("NotFound", e.what)
            },
        )
        is SyncError.Secrets -> join(
            "Secrets",
            when (val e = error.error) {
                is SecretStoreError.Unavailable -> listOf("Unavailable", e.cause)
                SecretStoreError.Denied -> listOf("Denied")
            },
        )
        is SyncError.NotConfigured -> join("NotConfigured", listOf(error.reason))
    }

    fun decode(text: String): SyncError? {
        val fields = split(text)
        val branch = fields.firstOrNull() ?: return null
        val rest = fields.drop(1)
        return when (branch) {
            "SourceControl" -> sourceControl(rest)?.let(SyncError::SourceControl)
            "IssueTracker" -> issueTracker(rest)?.let(SyncError::IssueTracker)
            "Persistence" -> when (rest.getOrNull(0)) {
                "Storage" -> SyncError.Persistence(PersistenceError.Storage(rest.getOrElse(1) { "" }))
                "NotFound" -> SyncError.Persistence(PersistenceError.NotFound(rest.getOrElse(1) { "" }))
                else -> null
            }
            "Secrets" -> when (rest.getOrNull(0)) {
                "Unavailable" -> SyncError.Secrets(SecretStoreError.Unavailable(rest.getOrElse(1) { "" }))
                "Denied" -> SyncError.Secrets(SecretStoreError.Denied)
                else -> null
            }
            "NotConfigured" -> SyncError.NotConfigured(rest.getOrElse(0) { "" })
            else -> null
        }
    }

    private fun sourceControl(error: SourceControlError): List<String> = when (error) {
        SourceControlError.Unauthorized -> listOf("Unauthorized")
        is SourceControlError.RateLimited -> listOf("RateLimited", error.retryAfter?.toIsoString().orEmpty())
        is SourceControlError.Forbidden -> listOf("Forbidden", error.reason)
        is SourceControlError.NotFound -> listOf("NotFound", error.repository.source.name, error.repository.namespace, error.repository.name)
        is SourceControlError.Network -> listOf("Network", error.cause)
        is SourceControlError.CliNotInstalled -> listOf("CliNotInstalled", error.tool.name)
        is SourceControlError.CliFailed -> listOf("CliFailed", error.tool.name, error.exitCode.toString(), error.stderr)
        is SourceControlError.Parse -> listOf("Parse", error.cause)
    }

    private fun sourceControl(fields: List<String>): SourceControlError? = when (fields.getOrNull(0)) {
        "Unauthorized" -> SourceControlError.Unauthorized
        "RateLimited" -> SourceControlError.RateLimited(fields.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let(Duration::parseIsoString))
        "Forbidden" -> SourceControlError.Forbidden(fields.getOrElse(1) { "" })
        "NotFound" -> SourceControlError.NotFound(RepositoryRef(SourceSystem.valueOf(fields[1]), fields[2], fields[3]))
        "Network" -> SourceControlError.Network(fields.getOrElse(1) { "" })
        "CliNotInstalled" -> SourceControlError.CliNotInstalled(CliToolName.valueOf(fields[1]))
        "CliFailed" -> SourceControlError.CliFailed(CliToolName.valueOf(fields[1]), fields[2].toInt(), fields.getOrElse(3) { "" })
        "Parse" -> SourceControlError.Parse(fields.getOrElse(1) { "" })
        else -> null
    }

    private fun issueTracker(error: IssueTrackerError): List<String> = when (error) {
        IssueTrackerError.Unauthorized -> listOf("Unauthorized")
        is IssueTrackerError.RateLimited -> listOf("RateLimited", error.retryAfter?.toIsoString().orEmpty())
        is IssueTrackerError.NotFound -> listOf("NotFound", error.what)
        is IssueTrackerError.Network -> listOf("Network", error.cause)
        is IssueTrackerError.CliNotInstalled -> listOf("CliNotInstalled", error.tool.name)
        is IssueTrackerError.CliFailed -> listOf("CliFailed", error.tool.name, error.exitCode.toString(), error.stderr)
        is IssueTrackerError.Parse -> listOf("Parse", error.cause)
        is IssueTrackerError.Rejected -> listOf("Rejected", error.reason)
    }

    private fun issueTracker(fields: List<String>): IssueTrackerError? = when (fields.getOrNull(0)) {
        "Unauthorized" -> IssueTrackerError.Unauthorized
        "RateLimited" -> IssueTrackerError.RateLimited(fields.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let(Duration::parseIsoString))
        "NotFound" -> IssueTrackerError.NotFound(fields.getOrElse(1) { "" })
        "Network" -> IssueTrackerError.Network(fields.getOrElse(1) { "" })
        "CliNotInstalled" -> IssueTrackerError.CliNotInstalled(CliToolName.valueOf(fields[1]))
        "CliFailed" -> IssueTrackerError.CliFailed(CliToolName.valueOf(fields[1]), fields[2].toInt(), fields.getOrElse(3) { "" })
        "Parse" -> IssueTrackerError.Parse(fields.getOrElse(1) { "" })
        "Rejected" -> IssueTrackerError.Rejected(fields.getOrElse(1) { "" })
        else -> null
    }

    private fun join(branch: String, fields: List<String>): String = (listOf(branch) + fields).joinToString("|") { escape(it) }

    private fun escape(field: String) = field.replace("\\", "\\\\").replace("|", "\\|")

    private fun split(text: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var escaping = false
        text.forEach { c ->
            when {
                escaping -> { current.append(c); escaping = false }
                c == '\\' -> escaping = true
                c == '|' -> { fields += current.toString(); current.clear() }
                else -> current.append(c)
            }
        }
        fields += current.toString()
        return fields
    }
}
