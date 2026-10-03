package io.kodeline.infrastructure.jira

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.core.process.CommandFailure
import io.kodeline.core.process.CommandRunner
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.CliToolName
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.port.IssueTrackerPort
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// jira-cli (github.com/ankitpokhrel/jira-cli), reusing its authenticated session. Plain listings
// give keys; `jira issue view <KEY> --raw` gives the same issue JSON the REST API does, so the
// mapping is shared with the REST adapter. The board comes from jira-cli's own config.
class JiraCliIssueTracker(
    private val runner: CommandRunner,
    // "email:apiToken" (or a bare token) from the secret store; jira-cli reads JIRA_API_TOKEN.
    private val credentials: suspend () -> String? = { null },
    private val storyPointsField: String = "customfield_10016",
    private val jira: String = "jira",
    private val unpointedCountsAsOne: Boolean = false,
) : IssueTrackerPort {
    private val log = kodelineLogger("io.kodeline.infrastructure.jira.JiraCliIssueTracker")
    // jira-cli has no field listing: the configured field plus Jira Cloud's two usual ids.
    private val pointsFields = (listOf(storyPointsField) + KNOWN_POINT_FIELDS).distinct()

    override suspend fun whoAmI(): Either<IssueTrackerError, SourceIdentity> = either {
        val login = ensureNotNull(run("me").bind().lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }) {
            IssueTrackerError.Parse("`jira me` printed nothing")
        }
        // jira-cli prints only the login; the account id comes from any issue assigned to me.
        val accountId = run("issue", "list", "-a$login", "--plain", "--no-headers", "--columns", "key").bind()
            .keys().firstOrNull()
            ?.let { key -> viewIssue(key).bind().assigneeAccountId }
        SourceIdentity(SourceSystem.Jira, accountId ?: login, login)
    }

    override suspend fun sprints(board: BoardId): Either<IssueTrackerError, List<Sprint>> = either {
        val rows = run("sprint", "list", "--table", "--plain", "--no-headers").bind().lines().filter { it.isNotBlank() }
        val sprints = rows.mapNotNull { row ->
            val columns = row.split('\t').map { it.trim() }
            ensure(columns.size >= 6) { IssueTrackerError.Parse("unexpected sprint row: $row") }
            val (id, name, start, end) = columns
            val state = columns[5]
            val keys = run("sprint", "list", id, "--plain", "--no-headers", "--columns", "key").bind().keys()
            val issues = keys.map { viewIssue(it).bind() }
            toSprint(id, name, state, start.toDate(), end.toDate(), SprintIssues.of(issues, pointsFields, unpointedCountsAsOne)).bind()
        }
        log.debug { what = "sprints fetched"; where = "jira-cli"; metadata("count" to sprints.size, "board" to board.value) }
        sprints
    }

    // `jira board list` prints a tab-separated table: ID, NAME, TYPE.
    override suspend fun boards(project: String?): Either<IssueTrackerError, List<JiraBoard>> = either {
        val args = listOf("board", "list") + (project?.let { listOf("-p", it) } ?: emptyList())
        run(*args.toTypedArray()).bind().lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("ID") }
            .mapNotNull { line ->
                val parts = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size >= 3 } ?: line.split(Regex("\\s{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size < 3 || parts[0].toLongOrNull() == null) null else JiraBoard(BoardId(parts[0]), parts.subList(1, parts.size - 1).joinToString(" "), parts.last())
            }
            .toList()
    }

    // `jira project list` prints a tab-separated table starting with KEY and NAME.
    override suspend fun projects(): Either<IssueTrackerError, List<JiraProject>> = either {
        run("project", "list").bind().lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("KEY") }
            .mapNotNull { line ->
                val parts = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size >= 2 } ?: line.split(Regex("\\s{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size < 2 || !parts[0].matches(Regex("[A-Z][A-Z0-9_]*"))) null else JiraProject(parts[0], parts[1])
            }
            .toList()
    }

    override suspend fun tickets(me: SourceIdentity, window: SprintWindow): Either<IssueTrackerError, List<Ticket>> = either {
        // Assigned, reported or watched by me; `issue view --raw` then tells which roles apply.
        val login = me.login
        val jql = "(assignee = \"$login\" OR reporter = \"$login\" OR watcher = \"$login\") AND updated >= \"${window.start}\" AND updated < \"${window.end.plus(1, DateTimeUnit.DAY)}\""
        val keys = run("issue", "list", "-q", jql, "--plain", "--no-headers", "--columns", "key").bind().keys()
        val tickets = keys.mapNotNull { key ->
            viewIssue(key).bind().toTicket(pointsFields, me).fold({ error -> log.warn { what = "issue skipped"; where = key; why = error.message }; null }, { it })
        }
        log.debug { what = "tickets fetched"; where = "jira-cli"; who = me.login; metadata("count" to tickets.size) }
        tickets
    }

    private suspend fun viewIssue(key: String): Either<IssueTrackerError, IssueJson> = either {
        run("issue", "view", key, "--raw").bind().decodeJira<IssueJson>("issue $key").bind()
    }

    private suspend fun tokenEnvironment(): Map<String, String> =
        credentials()?.substringAfter(':')?.takeIf { it.isNotBlank() }?.let { mapOf("JIRA_API_TOKEN" to it) }.orEmpty()

    private suspend fun run(vararg args: String): Either<IssueTrackerError, String> = either {
        val result = runner.run(listOf(jira) + args, environment = tokenEnvironment()).mapLeft { failure ->
            when (failure) {
                is CommandFailure.NotFound -> IssueTrackerError.CliNotInstalled(CliToolName.Jira)
                is CommandFailure.TimedOut -> IssueTrackerError.Network("${failure.command} timed out after ${failure.after}")
                is CommandFailure.Io -> IssueTrackerError.Network(failure.cause)
            }
        }.bind()
        ensure(result.succeeded) { IssueTrackerError.CliFailed(CliToolName.Jira, result.exitCode, result.stderr.trim()) }
        result.stdout
    }

    private fun String.keys(): List<String> = lineSequence().map { it.trim().substringBefore('\t') }.filter { it.isNotEmpty() }.toList()

    private fun String.toDate(): LocalDate? = Either.catch { LocalDate.parse(take(10)) }.getOrNull()

    private companion object {
        val KNOWN_POINT_FIELDS = listOf("customfield_10016", "customfield_10039")
    }
}
