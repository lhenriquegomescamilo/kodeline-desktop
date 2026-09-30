package io.kodeline.testing

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SystemError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CliAuth
import io.kodeline.domain.model.CliInstaller
import io.kodeline.domain.model.CliTool
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraCliSetup
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.port.CliLocatorPort
import io.kodeline.domain.port.CliSetupPort
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SourceControlPort
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

// Records every published event (in order) and still emits it, so specs assert on `published`.
class RecordingDomainEventBus : DomainEventBus {
    private val flow = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 256)
    val published = mutableListOf<DomainEvent>()
    override val events: SharedFlow<DomainEvent> = flow.asSharedFlow()

    override suspend fun publish(event: DomainEvent) {
        published += event
        flow.emit(event)
    }

    inline fun <reified E : DomainEvent> of(): List<E> = published.filterIsInstance<E>()
}

class FakeSourceControl(
    override val source: SourceSystem,
    var identity: SourceIdentity = SourceIdentity(source, "77", "lcamilo"),
    var mergeRequests: List<Contribution.MergeRequest> = emptyList(),
    var commits: List<Contribution.Commit> = emptyList(),
    var reviews: List<Contribution.Review> = emptyList(),
    var failure: SourceControlError? = null,
    // Failures of one call only, by name ("mergeRequests"), when the others must still answer.
    var failingCalls: Map<String, SourceControlError> = emptyMap(),
) : SourceControlPort {
    val calls = mutableListOf<String>()

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = answer("whoAmI") { identity }
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow) = answer("mergeRequests") { mergeRequests }
    override suspend fun commits(me: SourceIdentity, window: SprintWindow) = answer("commits") { commits }
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow) = answer("reviews") { reviews }

    private fun <A> answer(call: String, value: () -> A): Either<SourceControlError, A> {
        calls += call
        return (failure ?: failingCalls[call])?.left() ?: value().right()
    }
}

class FakeIssueTracker(
    var identity: SourceIdentity = SourceIdentity(SourceSystem.Jira, "acc-1", "luis@example.com"),
    var sprints: List<Sprint> = emptyList(),
    var tickets: List<Ticket> = emptyList(),
    var boards: List<JiraBoard> = emptyList(),
    var projects: List<JiraProject> = emptyList(),
    var failure: IssueTrackerError? = null,
) : IssueTrackerPort {
    val calls = mutableListOf<String>()

    override suspend fun whoAmI(): Either<IssueTrackerError, SourceIdentity> = answer("whoAmI") { identity }
    override suspend fun sprints(board: BoardId) = answer("sprints") { sprints }
    override suspend fun tickets(me: SourceIdentity, window: SprintWindow) = answer("tickets") { tickets }
    override suspend fun boards(project: String?) = answer("boards") { boards }
    override suspend fun projects() = answer("projects") { projects }

    private fun <A> answer(call: String, value: () -> A): Either<IssueTrackerError, A> {
        calls += call
        return failure?.left() ?: value().right()
    }
}

class FakeCliSetup(
    var installers: Map<CliToolName, CliInstaller> = emptyMap(),
    var installFailure: SystemError? = null,
    var configureFailure: SystemError? = null,
    var boardId: BoardId = BoardId("12"),
    var onInstall: (CliToolName) -> Unit = {},
) : CliSetupPort {
    val installed = mutableListOf<CliToolName>()
    val configured = mutableListOf<JiraCliSetup>()

    override suspend fun installer(tool: CliToolName): Either<SystemError, CliInstaller?> = installers[tool].right()

    override suspend fun install(tool: CliToolName): Either<SystemError, Unit> {
        installFailure?.let { return it.left() }
        installed += tool
        onInstall(tool)
        return Unit.right()
    }

    override suspend fun configureJira(setup: JiraCliSetup): Either<SystemError, BoardId> {
        configureFailure?.let { return it.left() }
        configured += setup
        return boardId.right()
    }
}

class FakeCliLocator(
    var installed: Map<CliToolName, CliTool> = emptyMap(),
    var auth: Map<CliToolName, CliAuth> = emptyMap(),
    var failing: Set<CliToolName> = emptySet(),
) : CliLocatorPort {
    override suspend fun locate(tool: CliToolName): Either<SystemError, CliTool?> =
        if (tool in failing) SystemError.Io("cannot run ${tool.command}").left() else installed[tool].right()

    override suspend fun authStatus(tool: CliTool): Either<SystemError, CliAuth> =
        (auth[tool.name] ?: CliAuth.NotAuthenticated).right()
}
