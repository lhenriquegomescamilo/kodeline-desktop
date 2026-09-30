package io.kodeline.infrastructure.github

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.port.SourceControlPort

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
        // On GraphQL errors gh exits non-zero but still prints the envelope, whose errors say
        // more than the exit code (a missing scope, SSO, an unknown organisation).
        if (!result.succeeded && !result.stdout.contains("\"errors\"")) raise(SourceControlError.CliFailed(CliToolName.Gh, result.exitCode, result.stderr.trim()))
        result.stdout
    }
}
