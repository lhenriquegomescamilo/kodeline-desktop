package io.kodeline.ui.presentation

import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncStage
import kotlin.time.Duration
import kotlin.time.Instant

enum class StepTone { Info, Success, Error }

// source: the source the step belongs to, null for cycle-wide steps (sprint closed, velocity).
data class SyncStep(val text: String, val at: Instant, val tone: StepTone = StepTone.Info, val source: SourceSystem? = null)

// What one sync cycle looked like, narrated from the domain events: the steps in order, which
// sources finished, and how long it took. Pure, so the reducer is testable without a UI.
data class SyncActivity(
    val startedAt: Instant? = null,
    val finishedAt: Instant? = null,
    val steps: List<SyncStep> = emptyList(),
    val finished: Set<SourceSystem> = emptySet(),
    val failed: Set<SourceSystem> = emptySet(),
) {
    val isRunning: Boolean get() = startedAt != null && finishedAt == null

    fun elapsed(now: Instant): Duration? = startedAt?.let { (finishedAt ?: now) - it }

    // Fraction of the sources that finished, or null while nothing is known yet.
    fun progress(enabledSources: Int): Float? = if (enabledSources <= 0 || finished.isEmpty()) null else (finished.size.toFloat() / enabledSources).coerceIn(0f, 1f)

    fun finished(at: Instant): SyncActivity = if (startedAt == null) this else copy(finishedAt = at)

    fun on(event: DomainEvent): SyncActivity = when (event) {
        is DomainEvent.SyncEvent.SyncStarted -> step(Strings.stepStarted.replaceFirst("%s", Format.source(event.source)).replaceFirst("%s", if (event.method == io.kodeline.domain.model.AccessMethod.Cli) "CLI" else "API"), event.occurredAt, source = event.source)
        is DomainEvent.SyncEvent.SyncProgressed -> step(stage(event.stage).replaceFirst("%s", Format.source(event.source)).replaceFirst("%d", Format.int(event.count)), event.occurredAt, source = event.source)
        is DomainEvent.SyncEvent.SyncCompleted -> step(Strings.stepCompleted.replace("%s", Format.source(event.source)), event.occurredAt, StepTone.Success, event.source).copy(finished = finished + event.source)
        is DomainEvent.SyncEvent.SyncFailed -> step(Strings.stepFailed.replaceFirst("%s", Format.source(event.source)).replaceFirst("%s", event.error.message), event.occurredAt, StepTone.Error, event.source).copy(finished = finished + event.source, failed = failed + event.source)
        is DomainEvent.SprintEvent.SprintClosed -> step(Strings.stepSprintClosed.replace("%d", Format.int(event.delivered.value)), event.occurredAt)
        is DomainEvent.SprintEvent.VelocityRecalculated -> step(Strings.stepVelocity, event.occurredAt)
        is DomainEvent.ContributionEvent, is DomainEvent.IntegrationEvent, is DomainEvent.SettingsEvent, is DomainEvent.CloudEvent, is DomainEvent.UpdateEvent -> this
    }

    private fun step(text: String, at: Instant, tone: StepTone = StepTone.Info, source: SourceSystem? = null) = copy(steps = (steps + SyncStep(text, at, tone, source)).takeLast(MAX_STEPS))

    private fun stage(stage: SyncStage): String = when (stage) {
        SyncStage.MergeRequests -> Strings.stepMergeRequests
        SyncStage.Commits -> Strings.stepCommits
        SyncStage.Reviews -> Strings.stepReviews
        SyncStage.Sprints -> Strings.stepSprints
        SyncStage.Tickets -> Strings.stepTickets
        SyncStage.Stored -> Strings.stepStored
    }

    companion object {
        // The panel is collapsible and scrolls, so a whole cycle fits.
        const val MAX_STEPS = 200
        val Idle = SyncActivity()
        fun started(at: Instant) = SyncActivity(startedAt = at)
    }
}
