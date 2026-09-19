package com.perf.infrastructure.github

import arrow.core.Either
import arrow.core.raise.either
import com.perf.core.process.CommandFailure
import com.perf.core.process.CommandRunner
import com.perf.domain.error.SourceControlError
import com.perf.domain.model.CliToolName
import com.perf.domain.port.SourceControlPort

// The same GraphQL documents through `gh api graphql -f query=... -f q=...`, reusing the
// session gh already holds. Nothing secret ever appears on the command line.
class GitHubCliSourceControl(
    runner: CommandRunner,
    organisation: String,
    gh: String = "gh",
) : SourceControlPort by GraphqlSourceControl(organisation, CliGraphqlTransport(runner, gh))

internal class CliGraphqlTransport(private val runner: CommandRunner, private val gh: String) : GraphqlTransport {
    override suspend fun execute(document: String, variables: Map<String, String>): Either<SourceControlError, String> = either {
        val command = listOf(gh, "api", "graphql") +
            variables.flatMap { (name, value) -> listOf("-f", "$name=$value") } +
            listOf("-f", "query=$document")
        val result = runner.run(command).mapLeft { failure ->
            when (failure) {
                is CommandFailure.NotFound -> SourceControlError.CliNotInstalled(CliToolName.Gh)
                is CommandFailure.TimedOut -> SourceControlError.Network("gh timed out after ${failure.after}")
                is CommandFailure.Io -> SourceControlError.Network(failure.cause)
            }
        }.bind()
        if (!result.succeeded) raise(SourceControlError.CliFailed(CliToolName.Gh, result.exitCode, result.stderr.trim()))
        result.stdout
    }
}
