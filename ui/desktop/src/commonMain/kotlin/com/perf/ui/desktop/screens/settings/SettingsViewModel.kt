package com.perf.ui.desktop.screens.settings

import arrow.core.Either
import com.perf.application.readmodel.IntegrationStatus
import com.perf.application.usecase.ClearLocalCache
import com.perf.application.usecase.ConfigureIntegration
import com.perf.application.usecase.GetIntegrationStatus
import com.perf.application.usecase.SaveSettings
import com.perf.domain.error.DomainError
import com.perf.domain.model.AccessMethod
import com.perf.domain.model.Appearance
import com.perf.domain.model.BoardId
import com.perf.domain.model.IntegrationSettings
import com.perf.domain.model.MetricsSettings
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.SyncSettings
import com.perf.ui.desktop.Format
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class IntegrationForm(
    val source: SourceSystem,
    val accessMethod: AccessMethod = AccessMethod.Api,
    val organisation: String = "",
    val instanceUrl: String = "",
    val boardId: String = "",
    val storyPointsField: String = IntegrationSettings.DEFAULT_STORY_POINTS_FIELD,
    val token: String = "",
) {
    fun differsFrom(settings: IntegrationSettings): Boolean =
        accessMethod != settings.accessMethod || organisation != settings.organisation || instanceUrl != settings.instanceUrl ||
            boardId != settings.boardId?.value.orEmpty() || storyPointsField != settings.storyPointsField || token.isNotBlank() || !settings.enabled

    companion object {
        fun from(settings: IntegrationSettings) = IntegrationForm(
            settings.source, settings.accessMethod, settings.organisation, settings.instanceUrl, settings.boardId?.value.orEmpty(), settings.storyPointsField,
        )
    }
}

data class SettingsForm(
    val integrations: Map<SourceSystem, IntegrationForm>,
    val metrics: MetricsSettings,
    val sync: SyncSettings,
    val appearance: Appearance,
) {
    fun integration(source: SourceSystem) = integrations[source] ?: IntegrationForm(source)

    companion object {
        fun from(settings: Settings) = SettingsForm(
            SourceSystem.entries.associateWith { IntegrationForm.from(settings.integration(it)) },
            settings.metrics,
            settings.sync,
            settings.appearance,
        )
    }
}

class SettingsViewModel(
    private val getStatus: GetIntegrationStatus,
    private val configureIntegration: ConfigureIntegration,
    private val saveSettings: SaveSettings,
    private val clearLocalCache: ClearLocalCache,
    shell: ShellViewModel,
    scope: CoroutineScope,
) : ScreenViewModel<IntegrationStatus>(shell, scope) {
    private val _form = MutableStateFlow<SettingsForm?>(null)
    val form: StateFlow<SettingsForm?> = _form.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    override suspend fun load(sprintId: SprintId?): Either<DomainError, IntegrationStatus> =
        getStatus().onRight { status -> if (_form.value == null) _form.value = SettingsForm.from(status.settings) }

    fun updateIntegration(source: SourceSystem, change: (IntegrationForm) -> IntegrationForm) {
        _form.value = _form.value?.let { it.copy(integrations = it.integrations + (source to change(it.integration(source)))) }
    }

    fun updateMetrics(change: (MetricsSettings) -> MetricsSettings) { _form.value = _form.value?.let { it.copy(metrics = change(it.metrics)) } }
    fun updateSync(change: (SyncSettings) -> SyncSettings) { _form.value = _form.value?.let { it.copy(sync = change(it.sync)) } }
    fun updateAppearance(appearance: Appearance) { _form.value = _form.value?.copy(appearance = appearance) }
    fun dismissMessage() { _message.value = null }

    fun save() {
        val form = _form.value ?: return
        val current = (state.value as? com.perf.ui.desktop.UiState.Ready)?.data?.settings ?: return
        scope.launch {
            _saving.value = true
            val failures = mutableListOf<String>()
            SourceSystem.entries.forEach { source ->
                val integration = form.integration(source)
                val configured = integration.organisation.isNotBlank() || integration.instanceUrl.isNotBlank() || integration.token.isNotBlank() || integration.accessMethod == AccessMethod.Cli
                if (configured && integration.differsFrom(current.integration(source))) {
                    configureIntegration(
                        ConfigureIntegration.Command(
                            source = source,
                            accessMethod = integration.accessMethod,
                            organisation = integration.organisation,
                            instanceUrl = integration.instanceUrl,
                            boardId = integration.boardId.trim().takeIf { it.isNotEmpty() }?.let(::BoardId),
                            storyPointsField = integration.storyPointsField,
                            token = integration.token.takeIf { it.isNotBlank() },
                        ),
                    ).onLeft { failures += "${Format.source(source)}: ${it.message}" }
                }
            }
            saveSettings(form.metrics, form.sync, form.appearance).onLeft { failures += it.message }
            _form.value = null
            shell.refreshSettings()
            refresh()
            _message.value = if (failures.isEmpty()) Strings.saved else failures.joinToString("\n")
            _saving.value = false
        }
    }

    fun clearCache() {
        scope.launch {
            clearLocalCache().fold({ _message.value = it.message }, { _message.value = Strings.cacheCleared })
            shell.reloadSprints()
            shell.bump()
        }
    }

    fun syncNow() = shell.syncNow()
}
