package io.kodeline.domain.event

import io.kodeline.domain.error.SyncError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.MergeRequestRef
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

    sealed interface SettingsEvent : DomainEvent {
        // The settings as they were and as they are, so subscribers can tell what changed.
        data class SettingsSaved(val before: Settings, val after: Settings, override val occurredAt: Instant) : SettingsEvent
    }
}
