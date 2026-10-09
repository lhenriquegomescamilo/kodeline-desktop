package io.kodeline.domain.model

import io.kodeline.domain.error.SyncError
import kotlin.time.Instant

data class IntegrationSettings(
    val source: SourceSystem,
    val enabled: Boolean = false,
    val accessMethod: AccessMethod = AccessMethod.Api,
    // GitHub organisation, GitLab group, or Jira project key.
    val organisation: String = "",
    // GitLab instance or Jira site; empty means the public default.
    val instanceUrl: String = "",
    val boardId: BoardId? = null,
    val storyPointsField: String = DEFAULT_STORY_POINTS_FIELD,
    val tokenExpiresAt: Instant? = null,
) {
    fun using(method: AccessMethod): IntegrationSettings = copy(accessMethod = method)
    fun withBoard(boardId: BoardId?): IntegrationSettings = copy(boardId = boardId)
    fun withStoryPointsField(field: String): IntegrationSettings = copy(storyPointsField = field.ifBlank { DEFAULT_STORY_POINTS_FIELD })
    fun enabled(value: Boolean): IntegrationSettings = copy(enabled = value)

    fun configured(
        accessMethod: AccessMethod,
        organisation: String,
        instanceUrl: String,
        boardId: BoardId?,
        storyPointsField: String,
        tokenExpiresAt: Instant?,
    ): IntegrationSettings = copy(
        accessMethod = accessMethod,
        organisation = organisation,
        instanceUrl = instanceUrl,
        boardId = boardId,
        storyPointsField = storyPointsField.ifBlank { DEFAULT_STORY_POINTS_FIELD },
        tokenExpiresAt = tokenExpiresAt,
    )

    companion object {
        const val DEFAULT_STORY_POINTS_FIELD = "customfield_10016"
        const val GITLAB_URL = "https://gitlab.com"

        // glab names an instance by its host (`--hostname gitlab.example.com`), the settings by URL.
        fun gitLabHost(instanceUrl: String): String = instanceUrl.ifBlank { GITLAB_URL }.substringAfter("://").substringBefore('/')
    }
}

data class MetricsSettings(
    val sprintLengthDays: Int = 14,
    val countReviewsAsContribution: Boolean = true,
    val linkMergeRequestsByKey: Boolean = true,
    val countUnpointedAsOne: Boolean = false,
    val firstResponseTargetHours: Int = 8,
)

// The window's glass (macOS): on or off, how much of the desktop shows through and how blurred it
// is, each level 0–100.
data class TranslucencySettings(
    val enabled: Boolean = true,
    val transparency: Int = 50,
    val blur: Int = 50,
)

data class SyncSettings(
    val frequencyMinutes: Int = 30,
)

data class Settings(
    val integrations: Map<SourceSystem, IntegrationSettings> = SourceSystem.entries.associateWith { IntegrationSettings(it) },
    val metrics: MetricsSettings = MetricsSettings(),
    val sync: SyncSettings = SyncSettings(),
    val appearance: Appearance = Appearance.System,
    val translucency: TranslucencySettings = TranslucencySettings(),
    val language: Language = Language.System,
    val theme: Theme = Theme.Default,
    val cloud: CloudSettings = CloudSettings(),
    val updates: UpdateSettings = UpdateSettings(),
) {
    fun integration(source: SourceSystem): IntegrationSettings = integrations[source] ?: IntegrationSettings(source)
    fun accessMethod(source: SourceSystem): AccessMethod = integration(source).accessMethod
    fun withIntegration(integration: IntegrationSettings): Settings = copy(integrations = integrations + (integration.source to integration))
    fun withAccessMethod(source: SourceSystem, method: AccessMethod): Settings = withIntegration(integration(source).using(method))
    fun withMetrics(metrics: MetricsSettings): Settings = copy(metrics = metrics)
    fun withSync(sync: SyncSettings): Settings = copy(sync = sync)
    fun withAppearance(appearance: Appearance): Settings = copy(appearance = appearance)
    fun withTranslucency(translucency: TranslucencySettings): Settings = copy(translucency = translucency)
    fun withLanguage(language: Language): Settings = copy(language = language)
    fun withTheme(theme: Theme): Settings = copy(theme = theme)
    fun withCloud(cloud: CloudSettings): Settings = copy(cloud = cloud)
    fun withUpdates(updates: UpdateSettings): Settings = copy(updates = updates)
    val enabledSources: List<SourceSystem> get() = SourceSystem.entries.filter { integration(it).enabled }

    companion object {
        val Default = Settings()
    }
}

// Steps a source goes through while syncing, so the UI can narrate what is happening.
enum class SyncStage { MergeRequests, Commits, Reviews, Sprints, Tickets, Stored }

sealed interface SyncOutcome {
    data class Completed(val contributions: Int, val tickets: Int, val sprints: Int) : SyncOutcome
    data class Failed(val error: SyncError) : SyncOutcome
}

data class SyncLogEntry(
    val source: SourceSystem,
    val method: AccessMethod,
    val startedAt: Instant,
    val finishedAt: Instant,
    val outcome: SyncOutcome,
)
