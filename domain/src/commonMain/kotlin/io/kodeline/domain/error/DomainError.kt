package io.kodeline.domain.error

import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.RepositoryRef
import kotlin.time.Duration

// Root of every sealed error branch. Fallible functions return Either<a branch, A>; nothing in
// the domain throws or names Exception in a signature. Adapters translate platform failures
// at their boundary and keep only a textual cause here.
sealed interface DomainError {
    val message: String
}

sealed interface ValidationError : DomainError {
    data class InvalidFormat(val field: String, val value: String) : ValidationError {
        override val message get() = "$field has an invalid format: '$value'"
    }

    data class OutOfRange(val field: String, val value: String) : ValidationError {
        override val message get() = "$field is out of range: $value"
    }

    data class Inconsistent(val reason: String) : ValidationError {
        override val message get() = reason
    }

    data class InvalidTransition(val from: String, val to: String) : ValidationError {
        override val message get() = "cannot move from $from to $to"
    }
}

sealed interface SourceControlError : DomainError {
    data object Unauthorized : SourceControlError {
        override val message get() = "source control rejected the credentials"
    }

    data class RateLimited(val retryAfter: Duration?) : SourceControlError {
        override val message get() = "source control rate limit reached" + (retryAfter?.let { ", retry after $it" } ?: "")
    }

    // Valid credentials without the permission (scope, SSO authorisation, role): the service's
    // own words say which one is missing. Retrying changes nothing.
    data class Forbidden(val reason: String) : SourceControlError {
        override val message get() = "source control refused access: $reason"
    }

    data class NotFound(val repository: RepositoryRef) : SourceControlError {
        override val message get() = "repository ${repository.fullName} not found"
    }

    data class Network(val cause: String) : SourceControlError {
        override val message get() = "network failure: $cause"
    }

    data class CliNotInstalled(val tool: CliToolName) : SourceControlError {
        override val message get() = "${tool.command} is not installed"
    }

    data class CliFailed(val tool: CliToolName, val exitCode: Int, val stderr: String) : SourceControlError {
        override val message get() = "${tool.command} exited with $exitCode: $stderr"
    }

    data class Parse(val cause: String) : SourceControlError {
        override val message get() = "cannot parse source control response: $cause"
    }
}

sealed interface IssueTrackerError : DomainError {
    data object Unauthorized : IssueTrackerError {
        override val message get() = "issue tracker rejected the credentials"
    }

    data class RateLimited(val retryAfter: Duration?) : IssueTrackerError {
        override val message get() = "issue tracker rate limit reached" + (retryAfter?.let { ", retry after $it" } ?: "")
    }

    data class NotFound(val what: String) : IssueTrackerError {
        override val message get() = "$what not found"
    }

    data class Network(val cause: String) : IssueTrackerError {
        override val message get() = "network failure: $cause"
    }

    data class CliNotInstalled(val tool: CliToolName) : IssueTrackerError {
        override val message get() = "${tool.command} is not installed"
    }

    data class CliFailed(val tool: CliToolName, val exitCode: Int, val stderr: String) : IssueTrackerError {
        override val message get() = "${tool.command} exited with $exitCode: $stderr"
    }

    data class Parse(val cause: String) : IssueTrackerError {
        override val message get() = "cannot parse issue tracker response: $cause"
    }

    // The tracker understood the request and refused it (HTTP 400): its own words are the message.
    data class Rejected(val reason: String) : IssueTrackerError {
        override val message get() = reason
    }
}

sealed interface PersistenceError : DomainError {
    data class Storage(val cause: String) : PersistenceError {
        override val message get() = "storage failure: $cause"
    }

    data class NotFound(val what: String) : PersistenceError {
        override val message get() = "$what not found"
    }
}

sealed interface SecretStoreError : DomainError {
    data class Unavailable(val cause: String) : SecretStoreError {
        override val message get() = "secret store unavailable: $cause"
    }

    data object Denied : SecretStoreError {
        override val message get() = "access to the secret store was denied"
    }
}

sealed interface SystemError : DomainError {
    data class ProcessFailed(val command: String, val exitCode: Int, val stderr: String) : SystemError {
        override val message get() = "'$command' exited with $exitCode: $stderr"
    }

    data class Io(val cause: String) : SystemError {
        override val message get() = "system failure: $cause"
    }

    data class NotSupported(val reason: String) : SystemError {
        override val message get() = reason
    }
}

// The Kodeline server, as the desktop sees it: whether to try again, sign in again, or give up.
sealed interface CloudError : DomainError {
    // No answer at all: no network, DNS, refused connection or timeout.
    data class Offline(val cause: String) : CloudError {
        override val message get() = "Kodeline server unreachable: $cause"
    }

    // The access token was refused; a refresh may fix it.
    data object Unauthenticated : CloudError {
        override val message get() = "the Kodeline server refused the access token"
    }

    // The refresh token no longer works (expired, revoked, or unknown): sign in again.
    data object SessionExpired : CloudError {
        override val message get() = "the Kodeline session ended; sign in again"
    }

    // The configured address is not a Kodeline server (https on kodeline.io); nothing was sent.
    data class ServerNotAllowed(val url: String) : CloudError {
        override val message get() = "'$url' is not a Kodeline server: only https://kodeline.io and its subdomains are allowed"
    }

    data object NotSignedIn : CloudError {
        override val message get() = "not signed in to Kodeline"
    }

    data class RateLimited(val retryAfter: Duration?) : CloudError {
        override val message get() = "too many attempts" + (retryAfter?.let { ", try again in $it" } ?: "")
    }

    // The server failed for now (`retryable` in its answer): the same request may work later.
    data class Retryable(val code: String, val reason: String) : CloudError {
        override val message get() = reason
    }

    // The server refused the request for good: sending it again changes nothing.
    data class Rejected(val code: String, val reason: String, val violations: List<String> = emptyList()) : CloudError {
        override val message get() = if (violations.isEmpty()) reason else "$reason: ${violations.joinToString("; ")}"
    }
}

// Finding, downloading and installing a new version of the app.
sealed interface UpdateError : DomainError {
    // Asking the Kodeline server or downloading from it failed.
    data class Server(val error: CloudError) : UpdateError {
        override val message get() = error.message
    }

    // The downloaded file is not the installer the Kodeline team published: it was thrown away.
    data class IntegrityFailed(val version: String, val reason: String) : UpdateError {
        override val message get() = "the installer of $version failed verification: $reason"
    }

    data class Io(val cause: String) : UpdateError {
        override val message get() = "update failure: $cause"
    }

    data class InstallFailed(val reason: String) : UpdateError {
        override val message get() = "the update could not be installed: $reason"
    }

    // A run from the sources, or a system without an installer: nothing to replace.
    data class NotSupported(val reason: String) : UpdateError {
        override val message get() = reason
    }

    data class Persistence(val error: PersistenceError) : UpdateError {
        override val message get() = error.message
    }
}

// Composes the lower branches so `when` stays exhaustive at every level.
sealed interface SyncError : DomainError {
    data class SourceControl(val error: SourceControlError) : SyncError {
        override val message get() = error.message
    }

    data class IssueTracker(val error: IssueTrackerError) : SyncError {
        override val message get() = error.message
    }

    data class Persistence(val error: PersistenceError) : SyncError {
        override val message get() = error.message
    }

    data class Secrets(val error: SecretStoreError) : SyncError {
        override val message get() = error.message
    }

    data class NotConfigured(val reason: String) : SyncError {
        override val message get() = reason
    }
}
