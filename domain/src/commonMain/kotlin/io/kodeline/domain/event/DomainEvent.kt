package io.kodeline.domain.event

import io.kodeline.domain.error.SyncError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.ReviewDirection
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.StoryPoints
import io.kodeline.domain.model.SyncStage
import io.kodeline.domain.model.TicketKey
import io.kodeline.domain.model.VelocityReport
import kotlin.time.Instant

// Published on the DomainEventBus after a successful write. Subscribers `when` exhaustively.
sealed interface DomainEvent {
    val occurredAt: Instant

    sealed interface SyncEvent : DomainEvent {
        data class SyncStarted(val source: SourceSystem, val method: AccessMethod, override val occurredAt: Instant) : SyncEvent
        data class SyncProgressed(val source: SourceSystem, val stage: SyncStage, val count: Int, override val occurredAt: Instant) : SyncEvent
        data class SyncCompleted(val source: SourceSystem, val contributions: Int, val tickets: Int, val sprints: Int, override val occurredAt: Instant) : SyncEvent
        data class SyncFailed(val source: SourceSystem, val error: SyncError, override val occurredAt: Instant) : SyncEvent
    }

    sealed interface ContributionEvent : DomainEvent {
        data class ContributionsRecorded(val count: Int, val source: SourceSystem, override val occurredAt: Instant) : ContributionEvent
        data class MergeRequestLinkedToTicket(val mergeRequest: MergeRequestRef, val ticket: TicketKey, override val occurredAt: Instant) : ContributionEvent
        data class ReviewRecorded(val review: MergeRequestRef, val outcome: ReviewOutcome, val direction: ReviewDirection, override val occurredAt: Instant) : ContributionEvent
    }

    sealed interface SprintEvent : DomainEvent {
        data class SprintClosed(val sprintId: SprintId, val committed: StoryPoints, val delivered: StoryPoints, override val occurredAt: Instant) : SprintEvent
        data class VelocityRecalculated(val report: VelocityReport, override val occurredAt: Instant) : SprintEvent
    }

    sealed interface IntegrationEvent : DomainEvent {
        data class CliDetected(val tool: CliTool, override val occurredAt: Instant) : IntegrationEvent
        data class AccessMethodChanged(val source: SourceSystem, val method: AccessMethod, override val occurredAt: Instant) : IntegrationEvent
    }

    sealed interface CloudEvent : DomainEvent {
        data class SignedIn(val email: String, override val occurredAt: Instant) : CloudEvent
        data class SignedOut(override val occurredAt: Instant) : CloudEvent
        data class MetricsPublished(val count: Int, override val occurredAt: Instant) : CloudEvent
        // Left in the queue for the next sync: the server was unreachable or failed for now.
        data class MetricsDeferred(val pending: Int, val offline: Boolean, override val occurredAt: Instant) : CloudEvent
        // Refused for good and dropped from the queue.
        data class MetricsRejected(val module: MetricsModule, val reason: String, override val occurredAt: Instant) : CloudEvent
        // The refresh token stopped working: the user has to sign in again.
        data class SessionExpired(override val occurredAt: Instant) : CloudEvent
    }

    sealed interface UpdateEvent : DomainEvent {
        // A version newer than this one was found, the first time it is seen.
        data class UpdateAvailable(val version: AppVersion, val downloadUrl: String, override val occurredAt: Instant) : UpdateEvent
        // The installer is running: the app quits and opens again on the new version.
        data class UpdateInstalling(val version: AppVersion, override val occurredAt: Instant) : UpdateEvent
        data class UpdateFailed(val version: AppVersion, val error: UpdateError, override val occurredAt: Instant) : UpdateEvent
    }

    sealed interface SettingsEvent : DomainEvent {
        // The settings as they were and as they are, so subscribers can tell what changed.
        data class SettingsSaved(val before: Settings, val after: Settings, override val occurredAt: Instant) : SettingsEvent
    }
}
