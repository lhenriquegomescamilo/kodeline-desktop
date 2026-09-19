package com.perf.app

import arrow.core.getOrElse
import com.perf.application.readmodel.SyncReport
import com.perf.application.usecase.CloseSprint
import com.perf.application.usecase.ComputeSprintVelocity
import com.perf.application.usecase.SyncContributions
import com.perf.core.logging.perfLogger
import com.perf.domain.event.DomainEvent
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SettingsRepository
import com.perf.ui.desktop.SyncTrigger
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// One sync cycle: close an ended sprint, sync every enabled source, recompute velocity after Jira.
// Scheduled by the frequency in settings (0 = manual only) and triggered on demand by the UI.
class SyncCoordinator(
    private val closeSprint: CloseSprint,
    private val syncContributions: SyncContributions,
    private val computeVelocity: ComputeSprintVelocity,
    private val settingsRepository: SettingsRepository,
    private val events: DomainEventBus,
    private val scope: CoroutineScope,
) : SyncTrigger {
    private val log = perfLogger("com.perf.app.SyncCoordinator")
    private val mutex = Mutex()
    private val _running = MutableStateFlow(false)
    override val running: StateFlow<Boolean> = _running.asStateFlow()

    fun start() {
        scope.launch {
            events.events.collect { event ->
                if (event is DomainEvent.SyncEvent.SyncCompleted && event.source == SourceSystem.Jira) computeVelocity()
            }
        }
        scope.launch {
            delay(3.seconds)
            if (settings().enabledSources.isNotEmpty()) syncNow()
            while (true) {
                val minutes = settings().sync.frequencyMinutes
                if (minutes <= 0) {
                    delay(1.minutes)
                } else {
                    delay(minutes.minutes)
                    syncNow()
                }
            }
        }
    }

    override suspend fun syncNow(): SyncReport? = mutex.withLock {
        _running.value = true
        try {
            closeSprint().onLeft { log.warn { what = "sprint not closed"; why = it.message } }
            val report = syncContributions().getOrElse { error ->
                log.warn { what = "sync not started"; why = error.message }
                return@withLock null
            }
            if (SourceSystem.Jira !in report.outcomes) computeVelocity()
            log.info {
                what = "sync cycle finished"
                where = "scheduler"
                why = "manual or scheduled"
                metadata("sources" to report.outcomes.keys.joinToString(), "failed" to report.failures.keys.joinToString())
            }
            report
        } finally {
            _running.value = false
        }
    }

    private suspend fun settings(): Settings = settingsRepository.load().getOrElse { Settings.Default }
}
