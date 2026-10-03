package io.kodeline.domain.port

import arrow.core.Either
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.error.SecretStoreError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SystemError
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliInstaller
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.AvailableUpdate
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.DownloadLink
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.CloudAccount
import io.kodeline.domain.model.CloudMetrics
import io.kodeline.domain.model.CloudSession
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsCapture
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.RemoteMetricsSummary
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.Developer
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketKey
import io.kodeline.domain.model.VelocityReport
import kotlinx.coroutines.flow.SharedFlow
import kotlin.time.Instant

// Outbound ports, named by role. Every implementation of a port passes the same contract test.

interface SourceControlPort {
    val source: SourceSystem
    suspend fun whoAmI(): Either<SourceControlError, SourceIdentity>
    suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>>
    suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>>
    suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>>
}

interface IssueTrackerPort {
    suspend fun whoAmI(): Either<IssueTrackerError, SourceIdentity>
    suspend fun sprints(board: BoardId): Either<IssueTrackerError, List<Sprint>>
    suspend fun tickets(me: SourceIdentity, window: SprintWindow): Either<IssueTrackerError, List<Ticket>>
    // Boards of a project, or every board the account can see when project is null.
    suspend fun boards(project: String? = null): Either<IssueTrackerError, List<JiraBoard>>
    // Every project the account can see.
    suspend fun projects(): Either<IssueTrackerError, List<JiraProject>>
}

interface ContributionRepository {
    suspend fun upsertAll(items: List<Contribution>): Either<PersistenceError, Int>
    suspend fun inWindow(window: SprintWindow, filter: ContributionFilter = ContributionFilter.All): Either<PersistenceError, List<Contribution>>
    suspend fun recent(limit: Int, filter: ContributionFilter = ContributionFilter.All): Either<PersistenceError, List<Contribution>>
    suspend fun clear(): Either<PersistenceError, Unit>
}

interface TicketRepository {
    suspend fun upsertAll(items: List<Ticket>): Either<PersistenceError, Int>
    suspend fun find(key: TicketKey): Either<PersistenceError, Ticket?>
    suspend fun bySprint(sprintId: SprintId): Either<PersistenceError, List<Ticket>>
    // Created, started or done inside the window.
    suspend fun inWindow(window: SprintWindow): Either<PersistenceError, List<Ticket>>
    suspend fun all(): Either<PersistenceError, List<Ticket>>
    suspend fun clear(): Either<PersistenceError, Unit>
}

interface SprintRepository {
    suspend fun upsertAll(items: List<Sprint>): Either<PersistenceError, Int>
    suspend fun find(id: SprintId): Either<PersistenceError, Sprint?>
    // Ordered by window start.
    suspend fun all(): Either<PersistenceError, List<Sprint>>
    suspend fun active(): Either<PersistenceError, Sprint?>
    suspend fun clear(): Either<PersistenceError, Unit>
}

interface DeveloperRepository {
    suspend fun save(developer: Developer): Either<PersistenceError, Unit>
    suspend fun me(): Either<PersistenceError, Developer?>
}

interface SettingsRepository {
    suspend fun load(): Either<PersistenceError, Settings>
    suspend fun save(settings: Settings): Either<PersistenceError, Unit>
}

interface SyncLogRepository {
    suspend fun record(entry: SyncLogEntry): Either<PersistenceError, Unit>
    suspend fun latest(): Either<PersistenceError, Map<SourceSystem, SyncLogEntry>>
    suspend fun clear(): Either<PersistenceError, Unit>
}

// Derived from sprints; kept so the dashboard reads the last computed report without recomputing.
interface VelocityReportRepository {
    suspend fun save(report: VelocityReport): Either<PersistenceError, Unit>
    suspend fun latest(): Either<PersistenceError, VelocityReport?>
}

interface SecretStore {
    suspend fun get(key: SecretKey): Either<SecretStoreError, String?>
    suspend fun put(key: SecretKey, value: String): Either<SecretStoreError, Unit>
    suspend fun delete(key: SecretKey): Either<SecretStoreError, Unit>
}

interface CliLocatorPort {
    // null = not installed.
    suspend fun locate(tool: CliToolName): Either<SystemError, CliTool?>
    suspend fun authStatus(tool: CliTool): Either<SystemError, CliAuth>
}

interface CliSetupPort {
    // null = nothing on this machine can install the tool for us.
    suspend fun installer(tool: CliToolName): Either<SystemError, CliInstaller?>
    suspend fun install(tool: CliToolName): Either<SystemError, Unit>
    // Writes jira-cli's configuration without prompts and returns the id of the chosen board.
    suspend fun configureJira(setup: JiraCliSetup): Either<SystemError, BoardId>
}

// The Kodeline server's accounts. register only creates the account; login starts a session.
interface CloudAccountPort {
    suspend fun register(email: String, displayName: String, password: String): Either<CloudError, CloudAccount>
    suspend fun login(email: String, password: String): Either<CloudError, CloudSession>
    // The refresh token works once: keep the one in the returned session.
    suspend fun refresh(refreshToken: String): Either<CloudError, CloudSession>
    suspend fun logout(accessToken: String): Either<CloudError, Unit>
}

interface MetricsUploadPort {
    suspend fun push(capture: MetricsCapture, accessToken: String): Either<CloudError, RemoteSnapshotId>
}

// What the account holds on the Kodeline server.
interface MetricsDownloadPort {
    // The newest capture of each module for each sprint selection, without bodies.
    suspend fun latest(accessToken: String): Either<CloudError, List<RemoteMetricsSummary>>

    // The bodies of these captures (at most MAX_IDS), as the server's JSON of `metrics`. Ids the
    // server does not know for this account are missing from the answer.
    suspend fun fetch(ids: List<RemoteSnapshotId>, accessToken: String): Either<CloudError, Map<RemoteSnapshotId, String>>

    companion object {
        const val MAX_IDS = 20
    }
}

// Per module and selection, the newest capture the account is known to hold. Emptied with the
// session, like the queue.
interface CloudMetricsRepository {
    // Kept unless the one held for its module and selection was captured later.
    suspend fun keep(metrics: CloudMetrics): Either<PersistenceError, Unit>
    suspend fun held(module: MetricsModule, selection: String): Either<PersistenceError, CloudMetrics?>
    suspend fun heldIds(): Either<PersistenceError, Set<RemoteSnapshotId>>
    suspend fun clear(): Either<PersistenceError, Unit>
}

// The captures waiting to be sent, oldest first, and per module and selection the last body sent.
interface PendingMetricsRepository {
    suspend fun enqueue(capture: MetricsCapture): Either<PersistenceError, Unit>
    suspend fun pending(): Either<PersistenceError, List<MetricsCapture>>
    suspend fun remove(key: IdempotencyKey): Either<PersistenceError, Unit>
    suspend fun lastPushedHash(module: MetricsModule, selection: String): Either<PersistenceError, String?>
    suspend fun markPushed(capture: MetricsCapture, at: Instant): Either<PersistenceError, Unit>
    suspend fun lastPushedAt(): Either<PersistenceError, Instant?>
    // Empties the queue and forgets what was sent (signing out).
    suspend fun clear(): Either<PersistenceError, Unit>
}

// The signed-in account, kept while its refresh token is in the SecretStore.
interface CloudAccountRepository {
    suspend fun load(): Either<PersistenceError, CloudAccount?>
    suspend fun save(account: CloudAccount): Either<PersistenceError, Unit>
    suspend fun clear(): Either<PersistenceError, Unit>
}

// The versions published on the Kodeline server.
interface ReleasePort {
    // No session needed. null = nothing published for this platform.
    suspend fun latest(platform: DesktopPlatform): Either<UpdateError, AvailableUpdate?>

    // A signed link for the session's account, refused with NOT_ALLOWED unless its beta request was
    // approved. null = nothing published for this platform.
    suspend fun link(platform: DesktopPlatform, accessToken: String): Either<CloudError, DownloadLink?>

    // Downloads the installer through `link` into `directory` and returns its path only when its
    // size, SHA-256 and signature are the published ones; otherwise nothing is left behind.
    suspend fun download(update: AvailableUpdate, link: DownloadLink, directory: String): Either<UpdateError, String>

    companion object {
        // The server's code for an account (or invite code) without an approved beta request.
        const val NOT_ALLOWED = "DOWNLOAD_NOT_ALLOWED"
    }
}

// The newest version found, shared by the app and the update agent (another process).
interface PendingUpdateRepository {
    suspend fun load(): Either<PersistenceError, PendingUpdate?>
    suspend fun save(update: PendingUpdate): Either<PersistenceError, Unit>
    suspend fun clear(): Either<PersistenceError, Unit>
}

// Replaces the installed app with a verified installer once the app has quit, then opens it again.
// Returns once the installer is on its way; the caller quits the app.
interface UpdateInstallerPort {
    suspend fun install(installer: String): Either<UpdateError, Unit>
}

// The operating system's scheduler, which runs `<executable> --check-updates` at login and every
// few hours, with or without the app open. Registering again replaces the previous registration.
interface UpdateAgentPort {
    suspend fun register(executable: String): Either<UpdateError, Unit>
}

// A notification from the operating system, for when the app is closed. link: opened on click.
interface DesktopNotifierPort {
    suspend fun notify(title: String, text: String, link: String?): Either<UpdateError, Unit>
}

interface DomainEventBus {
    val events: SharedFlow<DomainEvent>
    suspend fun publish(event: DomainEvent)
}
