package io.kodeline.ui.presentation.screens.settings

import arrow.core.Either
import io.kodeline.application.readmodel.CliDetection
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.application.usecase.ClearLocalCache
import io.kodeline.application.usecase.ConfigureIntegration
import io.kodeline.application.usecase.GetIntegrationStatus
import io.kodeline.application.usecase.InstallCliTool
import io.kodeline.application.usecase.ListJiraBoards
import io.kodeline.application.usecase.RegisterCloudAccount
import io.kodeline.application.usecase.SaveSettings
import io.kodeline.application.usecase.SetMetricsSharing
import io.kodeline.application.usecase.SetUpJira
import io.kodeline.application.usecase.SignInToCloud
import io.kodeline.application.usecase.SignOutOfCloud
import io.kodeline.application.usecase.VerifyCliSession
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SyncSettings
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ScreenViewModel
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// What "Guardar alterações" saves. The integrations are configured by their wizard.
data class SettingsForm(
    val metrics: MetricsSettings,
    val sync: SyncSettings,
    val appearance: Appearance,
    val translucency: TranslucencySettings,
    val language: Language,
    val theme: Theme,
    val storyPointsField: String,
    val updates: UpdateSettings,
) {
    companion object {
        fun from(settings: Settings) = SettingsForm(
            metrics = settings.metrics,
            sync = settings.sync,
            appearance = settings.appearance,
            translucency = settings.translucency,
            language = settings.language,
            theme = settings.theme,
            storyPointsField = settings.integration(SourceSystem.Jira).storyPointsField,
            updates = settings.updates,
        )
    }
}

// The "Kodeline Cloud" card while signed out. The password only lives here until it is sent.
data class CloudForm(
    val apiUrl: String = CloudSettings.DEFAULT_API_URL,
    val email: String = "",
    val displayName: String = "",
    val password: String = "",
    val creating: Boolean = false,
    val error: String? = null,
) {
    val canSubmit: Boolean get() = apiUrl.isNotBlank() && email.isNotBlank() && password.isNotBlank() && (!creating || displayName.isNotBlank())
}

class SettingsViewModel(
    private val getStatus: GetIntegrationStatus,
    private val configureIntegration: ConfigureIntegration,
    private val saveSettings: SaveSettings,
    private val clearLocalCache: ClearLocalCache,
    private val installCliTool: InstallCliTool,
    private val setUpJira: SetUpJira,
    private val listJiraBoards: ListJiraBoards,
    private val verifyCliSession: VerifyCliSession,
    private val signInToCloud: SignInToCloud,
    private val registerCloudAccount: RegisterCloudAccount,
    private val signOutOfCloud: SignOutOfCloud,
    private val setMetricsSharing: SetMetricsSharing,
    shell: ShellViewModel,
    scope: CoroutineScope,
) : ScreenViewModel<IntegrationStatus>(shell, scope) {
    private val _form = MutableStateFlow<SettingsForm?>(null)
    val form: StateFlow<SettingsForm?> = _form.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    // Installation waits for the user's explicit yes in a dialog.
    private val _pendingInstall = MutableStateFlow<CliDetection?>(null)
    val pendingInstall: StateFlow<CliDetection?> = _pendingInstall.asStateFlow()

    // The long-running step in progress per source (install, verification, board search, test):
    // the wizard shows it and blocks its own buttons meanwhile.
    private val _busy = MutableStateFlow<Map<SourceSystem, String>>(emptyMap())
    val busy: StateFlow<Map<SourceSystem, String>> = _busy.asStateFlow()

    private suspend fun <A> busy(source: SourceSystem, label: String, block: suspend () -> A): A {
        _busy.value = _busy.value + (source to label)
        try {
            return block()
        } finally {
            _busy.value = _busy.value - source
        }
    }

    private val _wizard = MutableStateFlow<WizardState?>(null)
    val wizard: StateFlow<WizardState?> = _wizard.asStateFlow()

    private val _cloudForm = MutableStateFlow(CloudForm())
    val cloudForm: StateFlow<CloudForm> = _cloudForm.asStateFlow()

    private val _cloudBusy = MutableStateFlow(false)
    val cloudBusy: StateFlow<Boolean> = _cloudBusy.asStateFlow()

    private val status: IntegrationStatus? get() = (state.value as? UiState.Ready)?.data

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, IntegrationStatus> {
        shell.refreshCloud()
        shell.cloud.value?.let { cloud -> if (_cloudForm.value == CloudForm()) _cloudForm.value = CloudForm(apiUrl = cloud.serverUrl, email = cloud.account?.email.orEmpty()) }
        return getStatus().onRight { status -> if (_form.value == null) _form.value = SettingsForm.from(status.settings) }
    }

    fun updateCloud(change: (CloudForm) -> CloudForm) { _cloudForm.value = change(_cloudForm.value).copy(error = null) }

    // Signs in, or creates the account and signs in; the password is dropped either way.
    fun submitCloud() {
        val form = _cloudForm.value
        if (!form.canSubmit || _cloudBusy.value) return
        scope.launch {
            _cloudBusy.value = true
            val result = if (form.creating) registerCloudAccount(RegisterCloudAccount.Command(form.apiUrl, form.email, form.displayName, form.password))
            else signInToCloud(SignInToCloud.Command(form.apiUrl, form.email, form.password))
            _cloudForm.value = form.copy(password = "", error = result.fold({ cloudErrorText(it, form.apiUrl) }, { null }))
            shell.refreshCloud()
            _cloudBusy.value = false
        }
    }

    fun signOutOfCloud() {
        scope.launch {
            _cloudBusy.value = true
            signOutOfCloud.invoke().onLeft { _message.value = it.message }
            shell.refreshCloud()
            _cloudBusy.value = false
        }
    }

    fun setSharing(on: Boolean) {
        scope.launch {
            setMetricsSharing(on).onLeft { _message.value = cloudErrorText(it, _cloudForm.value.apiUrl) }
            shell.refreshCloud()
        }
    }

    fun updateMetrics(change: (MetricsSettings) -> MetricsSettings) { _form.value = _form.value?.let { it.copy(metrics = change(it.metrics)) } }
    fun updateSync(change: (SyncSettings) -> SyncSettings) { _form.value = _form.value?.let { it.copy(sync = change(it.sync)) } }
    fun updateAutoInstall(on: Boolean) { _form.value = _form.value?.let { it.copy(updates = it.updates.copy(autoInstall = on)) } }
    fun updateAppearance(appearance: Appearance) { _form.value = _form.value?.copy(appearance = appearance) }
    fun updateTranslucency(change: (TranslucencySettings) -> TranslucencySettings) { _form.value = _form.value?.let { it.copy(translucency = change(it.translucency)) } }
    fun updateLanguage(language: Language) { _form.value = _form.value?.copy(language = language) }
    fun updateTheme(theme: Theme) { _form.value = _form.value?.copy(theme = theme) }
    fun updateStoryPointsField(field: String) { _form.value = _form.value?.copy(storyPointsField = field) }
    fun dismissMessage() { _message.value = null }

    fun askInstall(detection: CliDetection) { _pendingInstall.value = detection }
    fun dismissInstall() { _pendingInstall.value = null }

    fun confirmInstall() {
        val detection = _pendingInstall.value ?: return
        _pendingInstall.value = null
        scope.launch {
            busy(detection.tool.source, Strings.installing.replace("%s", detection.tool.command)) {
                installCliTool(detection.tool).fold(
                    { _message.value = "${detection.tool.command}: ${it.message}"; shell.notifyFailure(detection.tool.source, Strings.installCli.replace("%s", detection.tool.command), it.message) },
                    { _message.value = Strings.installedOk.replaceFirst("%s", it.name.command).replaceFirst("%s", it.version) },
                )
            }
            refresh()
        }
    }

    fun openWizard(source: SourceSystem) { status?.let { _wizard.value = wizardFor(source, it) } }
    fun closeWizard() { _wizard.value = null }
    fun updateWizard(change: (WizardState) -> WizardState) { _wizard.value = _wizard.value?.edited(change) }
    fun previousStep() { _wizard.value = _wizard.value?.moved(-1) }
    fun goToStep(step: WizardStep) { _wizard.value = _wizard.value?.copy(step = step, error = null) }

    fun nextStep() {
        val wizard = _wizard.value ?: return
        val status = status ?: return
        if (nextBlockedBy(wizard, status) == null) _wizard.value = wizard.moved(1)
    }

    // An answer that arrives after the wizard was closed, or opened for another source, is dropped.
    private fun updateOpen(source: SourceSystem, change: (WizardState) -> WizardState) {
        _wizard.value = _wizard.value?.takeIf { it.source == source }?.let(change) ?: _wizard.value
    }

    fun verifyCli() {
        val wizard = _wizard.value ?: return
        scope.launch {
            busy(wizard.source, Strings.verifying) {
                verifyCliSession(wizard.source, wizard.instanceUrl).fold(
                    { error -> updateOpen(wizard.source) { it.copy(verified = null, error = integrationErrorText(error, wizard.source)) } },
                    { identity -> updateOpen(wizard.source) { it.copy(verified = identity, error = null) } },
                )
            }
        }
    }

    fun findJiraBoards() {
        val wizard = _wizard.value?.takeIf { it.source == SourceSystem.Jira } ?: return
        scope.launch {
            busy(SourceSystem.Jira, Strings.searchingBoards) {
                listJiraBoards(wizard.instanceUrl, wizard.login, wizard.token).fold(
                    { error -> updateOpen(SourceSystem.Jira) { it.copy(error = integrationErrorText(error, SourceSystem.Jira)) } },
                    { tree ->
                        val boards = tree.allBoards
                        updateOpen(SourceSystem.Jira) {
                            it.copy(
                                tree = tree,
                                board = boards.firstOrNull { board -> board.id == it.savedBoard } ?: boards.singleOrNull(),
                                error = if (boards.isEmpty()) WizardProblem(Strings.noBoardsFound, WizardStep.Where) else null,
                            )
                        }
                    },
                )
            }
        }
    }

    // Validates and saves in one go: nothing is written unless the test passes.
    fun testAndSave() {
        val wizard = _wizard.value ?: return
        val test: suspend () -> Either<DomainError, SourceIdentity> = when (wizard.source) {
            SourceSystem.GitHub, SourceSystem.GitLab -> suspend {
                configureIntegration(
                    ConfigureIntegration.Command(
                        source = wizard.source,
                        accessMethod = wizard.method,
                        organisation = wizard.organisation,
                        instanceUrl = wizard.instanceUrl,
                        token = wizard.token.takeIf { wizard.method == AccessMethod.Api },
                    ),
                )
            }
            SourceSystem.Jira -> {
                val board = wizard.board ?: return
                suspend { setUpJira(SetUpJira.Command(wizard.method, wizard.instanceUrl, wizard.login, wizard.token, board)) }
            }
        }
        scope.launch {
            busy(wizard.source, Strings.testing) { test() }.fold(
                { error ->
                    updateOpen(wizard.source) { it.copy(error = integrationErrorText(error, wizard.source)) }
                    shell.notifyFailure(wizard.source, Strings.testAndSave, error.message)
                },
                { identity ->
                    _wizard.value = null
                    _message.value = Strings.integrationConnected.replaceFirst("%s", Format.source(wizard.source)).replaceFirst("%s", identity.login)
                },
            )
            shell.refreshSettings()
            refresh()
        }
    }

    fun save() {
        val form = _form.value ?: return
        scope.launch {
            _saving.value = true
            val failure = saveSettings(form.metrics, form.sync, form.appearance, form.translucency, form.language, form.theme, form.storyPointsField, form.updates).leftOrNull()
            _form.value = null
            shell.refreshSettings()
            refresh()
            _message.value = failure?.message ?: Strings.saved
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
