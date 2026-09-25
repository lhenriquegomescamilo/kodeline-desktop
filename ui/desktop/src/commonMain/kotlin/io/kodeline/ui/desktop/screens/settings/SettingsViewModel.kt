package io.kodeline.ui.desktop.screens.settings

import arrow.core.Either
import io.kodeline.application.readmodel.CliDetection
import io.kodeline.application.readmodel.IntegrationStatus
import io.kodeline.application.readmodel.JiraBoardTree
import io.kodeline.application.usecase.ClearLocalCache
import io.kodeline.application.usecase.ConfigureIntegration
import io.kodeline.application.usecase.GetIntegrationStatus
import io.kodeline.application.usecase.InstallCliTool
import io.kodeline.application.usecase.ListJiraBoards
import io.kodeline.application.usecase.RegisterCloudAccount
import io.kodeline.application.usecase.SetMetricsSharing
import io.kodeline.application.usecase.SignInToCloud
import io.kodeline.application.usecase.SignOutOfCloud
import io.kodeline.application.usecase.SaveSettings
import io.kodeline.application.usecase.SetUpJira
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SyncSettings
import io.kodeline.ui.desktop.Format
import io.kodeline.ui.desktop.ScreenViewModel
import io.kodeline.ui.desktop.ShellViewModel
import io.kodeline.ui.desktop.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// GitHub and GitLab: organisation/group, token when by API. Saved by "Guardar alterações".
data class IntegrationForm(
    val source: SourceSystem,
    val accessMethod: AccessMethod = AccessMethod.Api,
    val organisation: String = "",
    val instanceUrl: String = "",
    val token: String = "",
) {
    fun differsFrom(settings: IntegrationSettings): Boolean =
        accessMethod != settings.accessMethod || organisation != settings.organisation || instanceUrl != settings.instanceUrl || token.isNotBlank() || !settings.enabled

    companion object {
        fun from(settings: IntegrationSettings) = IntegrationForm(settings.source, settings.accessMethod, settings.organisation, settings.instanceUrl)
    }
}

// Jira has its own "Configurar": one form for either method, the board chosen by name. The
// account e-mail and the token stay locked (the token is never shown, only a mask) until the
// user opens the padlock; a blank token keeps the one in the keychain.
data class JiraForm(
    val method: AccessMethod = AccessMethod.Api,
    val site: String = "",
    val login: String = "",
    val token: String = "",
    val tree: JiraBoardTree? = null,
    val selected: JiraBoard? = null,
    val tokenStored: Boolean = false,
    val unlocked: Boolean = false,
) {
    val locked: Boolean get() = !unlocked && (tokenStored || login.isNotBlank())
    val canSearch: Boolean get() = site.isNotBlank() && login.isNotBlank() && (token.isNotBlank() || tokenStored)
    val isComplete: Boolean get() = canSearch && selected != null

    companion object {
        fun from(settings: IntegrationSettings, login: String?, tokenStored: Boolean) =
            JiraForm(method = settings.accessMethod, site = settings.instanceUrl, login = login.orEmpty(), tokenStored = tokenStored)
    }
}

data class SettingsForm(
    val integrations: Map<SourceSystem, IntegrationForm>,
    val jira: JiraForm,
    val metrics: MetricsSettings,
    val sync: SyncSettings,
    val appearance: Appearance,
    val language: Language,
    val theme: Theme,
    val storyPointsField: String,
) {
    fun integration(source: SourceSystem) = integrations[source] ?: IntegrationForm(source)

    companion object {
        fun from(status: IntegrationStatus): SettingsForm = from(status.settings, status.identities[SourceSystem.Jira]?.login, SourceSystem.Jira in status.storedTokens)

        fun from(settings: Settings, jiraLogin: String? = null, jiraTokenStored: Boolean = false) = SettingsForm(
            integrations = listOf(SourceSystem.GitHub, SourceSystem.GitLab).associateWith { IntegrationForm.from(settings.integration(it)) },
            jira = JiraForm.from(settings.integration(SourceSystem.Jira), jiraLogin, jiraTokenStored),
            metrics = settings.metrics,
            sync = settings.sync,
            appearance = settings.appearance,
            language = settings.language,
            theme = settings.theme,
            storyPointsField = settings.integration(SourceSystem.Jira).storyPointsField,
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

    // The long-running step in progress per source card (install, board search, Jira setup,
    // validation on save): each card shows its own progress and blocks its own buttons.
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

    private val _cloudForm = MutableStateFlow(CloudForm())
    val cloudForm: StateFlow<CloudForm> = _cloudForm.asStateFlow()

    private val _cloudBusy = MutableStateFlow(false)
    val cloudBusy: StateFlow<Boolean> = _cloudBusy.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, IntegrationStatus> {
        shell.refreshCloud()
        shell.cloud.value?.let { cloud -> if (_cloudForm.value == CloudForm()) _cloudForm.value = CloudForm(apiUrl = cloud.settings.apiUrl, email = cloud.account?.email.orEmpty()) }
        return getStatus().onRight { status -> if (_form.value == null) _form.value = SettingsForm.from(status) }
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

    fun updateIntegration(source: SourceSystem, change: (IntegrationForm) -> IntegrationForm) {
        _form.value = _form.value?.let { it.copy(integrations = it.integrations + (source to change(it.integration(source)))) }
    }

    fun updateJira(change: (JiraForm) -> JiraForm) { _form.value = _form.value?.let { it.copy(jira = change(it.jira)) } }
    fun updateMetrics(change: (MetricsSettings) -> MetricsSettings) { _form.value = _form.value?.let { it.copy(metrics = change(it.metrics)) } }
    fun updateSync(change: (SyncSettings) -> SyncSettings) { _form.value = _form.value?.let { it.copy(sync = change(it.sync)) } }
    fun updateAppearance(appearance: Appearance) { _form.value = _form.value?.copy(appearance = appearance) }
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

    fun findJiraBoards() {
        val jira = _form.value?.jira ?: return
        val savedBoard = (state.value as? io.kodeline.ui.desktop.UiState.Ready)?.data?.settings?.integration(SourceSystem.Jira)?.boardId
        scope.launch {
            busy(SourceSystem.Jira, Strings.searchingBoards) {
                listJiraBoards(jira.site, jira.login, jira.token).fold(
                    { _message.value = "Jira: ${it.message}"; shell.notifyFailure(SourceSystem.Jira, Strings.findBoards, it.message) },
                    { tree ->
                        val boards = tree.allBoards
                        val preselected = boards.firstOrNull { it.id == savedBoard } ?: boards.singleOrNull()
                        updateJira { it.copy(tree = tree, selected = preselected) }
                        if (boards.isEmpty()) _message.value = Strings.noBoardsFound else _boardDialogOpen.value = true
                    },
                )
            }
        }
    }

    private val _boardDialogOpen = MutableStateFlow(false)
    val boardDialogOpen: StateFlow<Boolean> = _boardDialogOpen.asStateFlow()

    fun selectJiraBoard(board: JiraBoard) = updateJira { it.copy(selected = board) }
    fun openBoardDialog() { if (_form.value?.jira?.tree != null) _boardDialogOpen.value = true }
    fun closeBoardDialog() { _boardDialogOpen.value = false }

    fun configureJira() {
        val jira = _form.value?.jira ?: return
        val board = jira.selected ?: return
        scope.launch {
            busy(SourceSystem.Jira, Strings.configuringJira) {
                setUpJira(SetUpJira.Command(jira.method, jira.site, jira.login, jira.token, board)).fold(
                    { _message.value = "Jira: ${it.message}"; shell.notifyFailure(SourceSystem.Jira, Strings.configure, it.message) },
                    { identity ->
                        _message.value = Strings.jiraConfigured.replaceFirst("%s", if (jira.method == AccessMethod.Cli) "CLI" else "API").replaceFirst("%s", identity.login)
                        _form.value = null
                    },
                )
            }
            shell.refreshSettings()
            refresh()
        }
    }

    fun save() {
        val form = _form.value ?: return
        val current = (state.value as? io.kodeline.ui.desktop.UiState.Ready)?.data?.settings ?: return
        scope.launch {
            _saving.value = true
            val failures = mutableListOf<String>()
            listOf(SourceSystem.GitHub, SourceSystem.GitLab).forEach { source ->
                val integration = form.integration(source)
                val configured = integration.organisation.isNotBlank() || integration.instanceUrl.isNotBlank() || integration.token.isNotBlank() || integration.accessMethod == AccessMethod.Cli
                if (configured && integration.differsFrom(current.integration(source))) {
                    busy(source, Strings.validating) {
                        configureIntegration(
                            ConfigureIntegration.Command(
                                source = source,
                                accessMethod = integration.accessMethod,
                                organisation = integration.organisation,
                                instanceUrl = integration.instanceUrl,
                                token = integration.token.takeIf { it.isNotBlank() },
                            ),
                        ).onLeft { failures += "${Format.source(source)}: ${it.message}"; shell.notifyFailure(source, Strings.validating, it.message) }
                    }
                }
            }
            saveSettings(form.metrics, form.sync, form.appearance, form.language, form.theme, form.storyPointsField).onLeft { failures += it.message }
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
