package io.kodeline.infrastructure.gitlab

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.port.SourceControlPort

// The same REST paths through `glab api <path>`, reusing the session glab already holds.
// glab prints the JSON body, so parsing is shared with the REST adapter. The host is always
// named: glab's own default may be another instance than the one in the settings.
class GitLabCliSourceControl(
    private val runner: CommandRunner,
    private val group: String,
    private val host: String = "gitlab.com",
    private val glab: String = "glab",
) : SourceControlPort {
    override val source: SourceSystem = SourceSystem.GitLab
    private val api = GitLabApi(group) { path -> fetch(path) }

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = api.whoAmI()
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = api.mergeRequests(me, window)
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = api.commits(me, window)
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = api.reviews(me, window)

    private suspend fun fetch(path: String): Either<SourceControlError, String> =
        runner.run(listOf(glab, "api", path, "--hostname", host)).mapLeft { failure ->
            when (failure) {
                is CommandFailure.NotFound -> SourceControlError.CliNotInstalled(CliToolName.Glab)
                is CommandFailure.TimedOut -> SourceControlError.Network("glab timed out after ${failure.after}")
                is CommandFailure.Io -> SourceControlError.Network(failure.cause)
            }
        }.flatMap { result ->
            if (result.succeeded) result.stdout.right() else SourceControlError.CliFailed(CliToolName.Glab, result.exitCode, result.stderr.trim()).left()
        }
}
