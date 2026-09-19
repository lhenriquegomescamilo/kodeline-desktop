package com.perf.domain.port

import arrow.core.Either
import com.perf.domain.error.IssueTrackerError
import com.perf.domain.error.PersistenceError
import com.perf.domain.error.SecretStoreError
import com.perf.domain.error.SourceControlError
import com.perf.domain.error.SystemError
import com.perf.domain.event.DomainEvent
import com.perf.domain.model.BoardId
import com.perf.domain.model.CliAuth
import com.perf.domain.model.CliTool
import com.perf.domain.model.CliInstaller
import com.perf.domain.model.CliToolName
import com.perf.domain.model.JiraBoard
import com.perf.domain.model.JiraCliSetup
import com.perf.domain.model.JiraProject
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.Developer
import com.perf.domain.model.SecretKey
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintWindow
import com.perf.domain.model.SyncLogEntry
import com.perf.domain.model.Ticket
import com.perf.domain.model.TicketKey
import com.perf.domain.model.VelocityReport
import kotlinx.coroutines.flow.SharedFlow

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

interface DomainEventBus {
    val events: SharedFlow<DomainEvent>
    suspend fun publish(event: DomainEvent)
}
