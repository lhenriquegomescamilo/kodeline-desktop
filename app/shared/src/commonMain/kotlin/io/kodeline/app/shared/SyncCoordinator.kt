package io.kodeline.app.shared

import arrow.core.getOrElse
import io.kodeline.application.readmodel.SyncReport
import io.kodeline.application.usecase.CloseSprint
import io.kodeline.application.usecase.ComputeSprintVelocity
import io.kodeline.application.usecase.PullMetricsFromCloud
import io.kodeline.application.usecase.SyncContributions
import io.kodeline.application.usecase.SyncMetricsToCloud
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.ui.presentation.SyncTrigger
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// One sync cycle: with sending on, download what the Kodeline account holds that this desktop
// lacks; close an ended sprint, sync every enabled source, recompute velocity after Jira; then,
// with sending on, capture and send what changed. The server's failures stay in the log and the
// report and never fail the cycle. Scheduled by the frequency in settings (0 = manual only)
// and triggered on demand by the UI; never at startup, so opening the app costs nothing until the
// user or the schedule asks.
class SyncCoordinator(
    private val closeSprint: CloseSprint,
    private val syncContributions: SyncContributions,
    private val computeVelocity: ComputeSprintVelocity,
    private val pullMetricsFromCloud: PullMetricsFromCloud,
    private val syncMetricsToCloud: SyncMetricsToCloud,
    private val settingsRepository: SettingsRepository,
    private val events: DomainEventBus,
    private val scope: CoroutineScope,
) : SyncTrigger {
    private val log = kodelineLogger("io.kodeline.app.SyncCoordinator")
    private val mutex = Mutex()
    private val _running = MutableStateFlow(false)
    override val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _nextSyncAt = MutableStateFlow<Instant?>(null)
    override val nextSyncAt: StateFlow<Instant?> = _nextSyncAt.asStateFlow()
    private var lastCycleEndedAt: Instant = Clock.System.now()

    fun start() {
        scope.launch {
            events.events.collect { event ->
                if (event is DomainEvent.SyncEvent.SyncCompleted && event.source == SourceSystem.Jira) computeVelocity()
            }
        }
        scope.launch {
            // The next cycle is due one frequency after the last one ended (the app start counts as
            // the first "end"), manual cycles included.
            // Settings are re-read at most a minute apart, so a new frequency applies without a restart.
            while (true) {
                val due = nextSyncAt(lastCycleEndedAt, settings().sync.frequencyMinutes)
                _nextSyncAt.value = due
                val wait = due?.let { it - Clock.System.now() }
                when {
                    wait == null -> delay(1.minutes)
                    wait <= Duration.ZERO -> syncNow()
                    else -> delay(minOf(wait, 1.minutes))
                }
            }
        }
    }

    override suspend fun syncNow(): SyncReport? = mutex.withLock {
        _running.value = true
        try {
            val pulled = pullMetricsFromCloud()
            closeSprint().onLeft { log.warn { what = "sprint not closed"; why = it.message } }
            val report = syncContributions().getOrElse { error ->
                log.warn { what = "sync not started"; why = error.message }
                return@withLock null
            }
            if (SourceSystem.Jira !in report.outcomes) computeVelocity()
            val cloud = syncMetricsToCloud()
            log.info {
                what = "sync cycle finished"
                where = "scheduler"
                why = "manual or scheduled"
                metadata(
                    "sources" to report.outcomes.keys.joinToString(),
                    "failed" to report.failures.keys.joinToString(),
                    "pulled" to pulled.toString(),
                    "cloud" to cloud.toString(),
                )
            }
            report.copy(cloud = cloud)
        } finally {
            lastCycleEndedAt = Clock.System.now()
            _running.value = false
        }
    }

    // Runs `block` with no sync running and none starting until it ends: the auto-update installs here.
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    private suspend fun settings(): Settings = settingsRepository.load().getOrElse { Settings.Default }

    companion object {
        // When the next scheduled cycle is due; null when syncing is manual only.
        fun nextSyncAt(lastCycleEndedAt: Instant, frequencyMinutes: Int): Instant? =
            if (frequencyMinutes <= 0) null else lastCycleEndedAt + frequencyMinutes.minutes
    }
}
