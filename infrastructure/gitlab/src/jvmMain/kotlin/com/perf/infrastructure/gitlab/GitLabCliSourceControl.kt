package com.perf.infrastructure.gitlab

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import com.perf.core.process.CommandFailure
import com.perf.core.process.CommandRunner
import com.perf.domain.error.SourceControlError
import com.perf.domain.model.CliToolName
import com.perf.domain.model.Contribution
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintWindow
import com.perf.domain.port.SourceControlPort

// The same REST paths through `glab api <path>`, reusing the session glab already holds.
// glab prints the JSON body, so parsing is shared with the REST adapter.
class GitLabCliSourceControl(
    private val runner: CommandRunner,
    private val group: String,
    private val glab: String = "glab",
) : SourceControlPort {
    override val source: SourceSystem = SourceSystem.GitLab
    private val api = GitLabApi(group) { path -> fetch(path) }

    override suspend fun whoAmI(): Either<SourceControlError, SourceIdentity> = api.whoAmI()
    override suspend fun mergeRequests(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.MergeRequest>> = api.mergeRequests(me, window)
    override suspend fun commits(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Commit>> = api.commits(me, window)
    override suspend fun reviews(me: SourceIdentity, window: SprintWindow): Either<SourceControlError, List<Contribution.Review>> = api.reviews(me, window)

    private suspend fun fetch(path: String): Either<SourceControlError, String> =
        runner.run(listOf(glab, "api", path)).mapLeft { failure ->
            when (failure) {
                is CommandFailure.NotFound -> SourceControlError.CliNotInstalled(CliToolName.Glab)
                is CommandFailure.TimedOut -> SourceControlError.Network("glab timed out after ${failure.after}")
                is CommandFailure.Io -> SourceControlError.Network(failure.cause)
            }
        }.flatMap { result ->
            if (result.succeeded) result.stdout.right() else SourceControlError.CliFailed(CliToolName.Glab, result.exitCode, result.stderr.trim()).left()
        }
}
