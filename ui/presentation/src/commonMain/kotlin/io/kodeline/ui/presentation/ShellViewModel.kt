package io.kodeline.ui.presentation

import arrow.core.Either
import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.application.readmodel.SprintOption
import io.kodeline.application.usecase.GetCloudStatus
import io.kodeline.application.usecase.ListSprints
import io.kodeline.application.usecase.LoadSettings
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.ui.presentation.navigation.Destination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

// What "Sincronizar agora" asks before a sync that sends the metrics: where to, under which account.
data class CloudSyncConfirmation(val apiUrl: String, val email: String)

// Cross-screen state: destination, the sprint every screen filters by, sync status and errors.
class ShellViewModel(
    private val listSprints: ListSprints,
    private val loadSettings: LoadSettings,
    private val syncTrigger: SyncTrigger,
    private val events: DomainEventBus,
    private val scope: CoroutineScope,
    private val getCloudStatus: GetCloudStatus,
    private val updateStatus: UpdateStatus,
) {
    private val _destination = MutableStateFlow(Destination.Overview)
    val destination: StateFlow<Destination> = _destination.asStateFlow()

    private val _sprints = MutableStateFlow<List<SprintOption>>(emptyList())
    val sprints: StateFlow<List<SprintOption>> = _sprints.asStateFlow()

    // Empty = the active sprint (or the latest known). Several = every screen filters by all of them.
    private val _selectedSprints = MutableStateFlow<Set<SprintId>>(emptySet())
    val selectedSprints: StateFlow<Set<SprintId>> = _selectedSprints.asStateFlow()

    private val _configured = MutableStateFlow(false)
    val configured: StateFlow<Boolean> = _configured.asStateFlow()

    private val _appearance = MutableStateFlow(Appearance.System)
    val appearance: StateFlow<Appearance> = _appearance.asStateFlow()

    // The window's glass: the saved settings, or the form's while Settings previews it.
    private var savedTranslucency = TranslucencySettings()
    private var previewedTranslucency: TranslucencySettings? = null
    private val _translucency = MutableStateFlow(TranslucencySettings())
    val translucency: StateFlow<TranslucencySettings> = _translucency.asStateFlow()

    private val _theme = MutableStateFlow(Theme.Default)
    val theme: StateFlow<Theme> = _theme.asStateFlow()

    // One truth for "is a sync running": the coordinator's, scheduled or manual.
    val syncing: StateFlow<Boolean> = syncTrigger.running
    val nextSyncAt: StateFlow<Instant?> = syncTrigger.nextSyncAt

    private val _syncActivity = MutableStateFlow(SyncActivity.Idle)
    val syncActivity: StateFlow<SyncActivity> = _syncActivity.asStateFlow()

    private val _enabledSources = MutableStateFlow(0)
    val enabledSources: StateFlow<Int> = _enabledSources.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    // The notification centre (bell in the top bar): communication errors and completed syncs.
    private val _notifications = MutableStateFlow(Notifications())
    val notifications: StateFlow<Notifications> = _notifications.asStateFlow()

    // The Kodeline account and the sending switch: the rail's indicator and the settings card.
    private val _cloud = MutableStateFlow<CloudStatus?>(null)
    val cloud: StateFlow<CloudStatus?> = _cloud.asStateFlow()

    // Set while the dialog before a manual sync that sends the metrics is open.
    private val _cloudConfirmation = MutableStateFlow<CloudSyncConfirmation?>(null)
    val cloudConfirmation: StateFlow<CloudSyncConfirmation?> = _cloudConfirmation.asStateFlow()

    // Bumped after anything that changes data so screens reload.
    private val _dataVersion = MutableStateFlow(0)
    val dataVersion: StateFlow<Int> = _dataVersion.asStateFlow()

    init {
        scope.launch {
            syncTrigger.running.collect { running ->
                val now = Clock.System.now()
                if (running) {
                    _syncActivity.value = SyncActivity.started(now)
                } else {
                    val finished = _syncActivity.value.finished(now)
                    _syncActivity.value = finished
                    _notifications.value = _notifications.value.cycleFinished(finished, now)
                }
            }
        }
        scope.launch {
            events.events.collect { event ->
                _syncActivity.value = _syncActivity.value.on(event)
                when (event) {
                    is DomainEvent.SyncEvent.SyncCompleted -> { reloadSprints(); bump() }
                    is DomainEvent.SyncEvent.SyncFailed -> {
                        _syncError.value = "${Strings.syncFailedPrefix} (${Format.source(event.source)}): ${event.error.message}"
                        _notifications.value = _notifications.value.syncFailed(event, _syncActivity.value)
                        bump()
                    }
                    is DomainEvent.SyncEvent.SyncStarted, is DomainEvent.SyncEvent.SyncProgressed -> Unit
                    is DomainEvent.SprintEvent.SprintClosed, is DomainEvent.SprintEvent.VelocityRecalculated -> { reloadSprints(); bump() }
                    is DomainEvent.IntegrationEvent.AccessMethodChanged -> refreshSettings()
                    is DomainEvent.IntegrationEvent.CliDetected -> Unit
                    is DomainEvent.ContributionEvent -> Unit
                    is DomainEvent.CloudEvent -> { _notifications.value = _notifications.value.cloud(event); refreshCloud() }
                    is DomainEvent.UpdateEvent -> _notifications.value = _notifications.value.update(event)
                    is DomainEvent.SettingsEvent.SettingsSaved -> {
                        _notifications.value = _notifications.value.settingsSaved(settingsChanges(event.before, event.after), event.occurredAt)
                        refreshCloud()
                    }
                }
            }
        }
        scope.launch {
            // Once per version and run: a version found while the app was closed is announced on opening.
            var announced: String? = null
            updateStatus.available.collect { update ->
                if (update == null || update.version.value == announced) return@collect
                announced = update.version.value
                val autoInstall = loadSettings().getOrNull()?.updates?.autoInstall ?: false
                val downloadPage = update.update.site + Strings.downloadPagePath
                _notifications.value = _notifications.value.updateAvailable(update, autoInstall, downloadPage, Clock.System.now())
            }
        }
        scope.launch { reloadSprints(); refreshSettings(); refreshCloud() }
    }

    fun navigate(destination: Destination) { _destination.value = destination }

    fun select(sprintIds: Set<SprintId>) { _selectedSprints.value = sprintIds }

    fun dismissSyncError() { _syncError.value = null }

    fun markNotificationsRead() { _notifications.value = _notifications.value.markAllRead() }
    fun clearNotifications() { _notifications.value = _notifications.value.clear() }
    fun notifyFailure(source: SourceSystem, action: String, message: String) {
        _notifications.value = _notifications.value.actionFailed(source, action, message, Clock.System.now())
    }

    // Every manual sync comes through here. With sending on it first asks, every time (the scheduled
    // sync does not: turning the switch on was the consent); with sending off it syncs at once.
    fun syncNow() {
        if (syncing.value) return
        scope.launch {
            refreshCloud()
            val cloud = _cloud.value
            if (cloud != null && cloud.sharing) _cloudConfirmation.value = CloudSyncConfirmation(cloud.serverUrl, cloud.account?.email.orEmpty())
            else runSync()
        }
    }

    fun confirmCloudSync() {
        if (_cloudConfirmation.value == null) return
        _cloudConfirmation.value = null
        scope.launch { runSync() }
    }

    fun dismissCloudSync() { _cloudConfirmation.value = null }

    private suspend fun runSync() {
        _syncError.value = null
        syncTrigger.syncNow()
        refreshSettings()
        refreshCloud()
        bump()
    }

    suspend fun refreshCloud() {
        getCloudStatus().onRight { _cloud.value = it }
    }

    fun bump() { _dataVersion.value = _dataVersion.value + 1 }

    suspend fun reloadSprints() {
        listSprints().onRight { options ->
            _sprints.value = options
            val known = options.map { it.id }.toSet()
            _selectedSprints.value = _selectedSprints.value.filterTo(LinkedHashSet()) { it in known }
        }
    }

    // Settings shows its unsaved glass live; null goes back to the saved one.
    fun previewTranslucency(preview: TranslucencySettings?) {
        previewedTranslucency = preview
        _translucency.value = preview ?: savedTranslucency
    }

    suspend fun refreshSettings() {
        loadSettings().onRight {
            _configured.value = it.enabledSources.isNotEmpty()
            _enabledSources.value = it.enabledSources.size
            _appearance.value = it.appearance
            savedTranslucency = it.translucency
            _translucency.value = previewedTranslucency ?: it.translucency
            _theme.value = it.theme
            Strings.language = resolveLanguage(it.language, systemLanguage())
        }
    }
}

// One screen's data, reloaded when the sprint, the data or the screen's own inputs change.
abstract class ScreenViewModel<T>(
    protected val shell: ShellViewModel,
    protected val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<UiState<T>>(UiState.Loading)
    val state: StateFlow<UiState<T>> = _state.asStateFlow()
    private val inputsVersion = MutableStateFlow(0)

    protected abstract suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, T>

    fun start() {
        scope.launch {
            combine(shell.selectedSprints, shell.dataVersion, inputsVersion) { sprints, data, inputs -> Triple(sprints, data, inputs) }
                .collectLatest { refresh() }
        }
    }

    protected fun inputsChanged() { inputsVersion.value = inputsVersion.value + 1 }

    fun refresh() {
        scope.launch {
            _state.value = load(shell.selectedSprints.value).fold({ UiState.Failed(it.message) }, { UiState.Ready(it) })
        }
    }
}
