package io.kodeline.infrastructure.jira

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.JiraBoard
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.SourceIdentity
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.port.IssueTrackerPort
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import java.util.Base64
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

// Jira REST v3 + Agile API. Credentials `email:apiToken` (Cloud, Basic) or a PAT (Data Center,
// Bearer). Story points live in a configurable custom field.
class JiraRestIssueTracker(
    private val http: HttpClient,
    private val credentials: suspend () -> String?,
    baseUrl: String,
    private val storyPointsField: String = "customfield_10016",
    private val unpointedCountsAsOne: Boolean = false,
) : IssueTrackerPort {
    private val base = baseUrl.trimEnd('/')
    private var cachedFields: List<FieldJson>? = null
    private val log = kodelineLogger("io.kodeline.infrastructure.jira.JiraRestIssueTracker")

    override suspend fun whoAmI(): Either<IssueTrackerError, SourceIdentity> = either {
        get("/rest/api/3/myself", notFound = "myself").bind().decodeJira<MyselfJson>("myself").bind().toIdentity()
    }

    override suspend fun sprints(board: BoardId): Either<IssueTrackerError, List<Sprint>> = either {
        val pages = mutableListOf<SprintJson>()
        var startAt = 0
        do {
            val page = get(
                "/rest/agile/1.0/board/${board.value}/sprint",
                mapOf("state" to "active,closed,future", "startAt" to startAt.toString(), "maxResults" to PAGE.toString()),
                notFound = "board ${board.value}",
            ).bind().decodeJira<SprintPageJson>("board ${board.value} sprints").bind()
            pages += page.values
            startAt += page.values.size
        } while (!page.isLast && page.values.isNotEmpty())

        val pointsFields = pointsFields().bind()
        val sprints = pages.mapNotNull { sprint ->
            val issues = get(
                "/rest/agile/1.0/sprint/${sprint.id}/issue",
                mapOf("fields" to "${pointsFields.joinToString(",")},status,issuetype", "maxResults" to "200"),
                notFound = "sprint ${sprint.id}",
            ).bind().decodeJira<IssuePageJson>("sprint ${sprint.id} issues").bind()
            sprint.toSprint(SprintIssues.of(issues.issues, pointsFields, unpointedCountsAsOne)).bind()
        }
        log.debug { what = "sprints fetched"; where = "board ${board.value}"; metadata("count" to sprints.size) }
        sprints
    }

    override suspend fun boards(project: String?): Either<IssueTrackerError, List<JiraBoard>> = either {
        val boards = mutableListOf<JiraBoard>()
        var startAt = 0
        while (true) {
            val params = buildMap { project?.let { put("projectKeyOrId", it) }; put("maxResults", PAGE.toString()); put("startAt", startAt.toString()) }
            val body = get("/rest/agile/1.0/board", params, notFound = project?.let { "boards of $it" } ?: "boards").bind()
            val page = Either.catch { jiraJson.decodeFromString<BoardPageJson>(body) }.mapLeft { IssueTrackerError.Parse(it.message ?: "invalid JSON") }.bind()
            boards += page.values.map { JiraBoard(BoardId(it.id.toString()), it.name, it.type, it.location?.projectKey) }
            if (page.isLast || page.values.isEmpty() || startAt >= PAGE * MAX_PAGES) break
            startAt += PAGE
        }
        boards
    }

    override suspend fun projects(): Either<IssueTrackerError, List<JiraProject>> = either {
        val projects = mutableListOf<JiraProject>()
        var startAt = 0
        while (true) {
            val body = get("/rest/api/3/project/search", mapOf("maxResults" to PAGE.toString(), "startAt" to startAt.toString()), notFound = "projects").bind()
            val page = Either.catch { jiraJson.decodeFromString<ProjectPageJson>(body) }.mapLeft { IssueTrackerError.Parse(it.message ?: "invalid JSON") }.bind()
            projects += page.values.map { JiraProject(it.key, it.name) }
            if (page.isLast || page.values.isEmpty() || startAt >= PAGE * MAX_PAGES) break
            startAt += PAGE
        }
        projects
    }

    override suspend fun tickets(me: SourceIdentity, window: SprintWindow): Either<IssueTrackerError, List<Ticket>> = either {
        // Assigned, reported or watched by me (commenting makes one a watcher by default); the
        // comments and issue links come along for my roles and the ticket density.
        val id = me.externalId
        val jql = "(assignee = \"$id\" OR reporter = \"$id\" OR watcher = \"$id\") AND updated >= \"${window.start}\" AND updated < \"${window.end.plus(1, DateTimeUnit.DAY)}\""
        val pointsFields = pointsFields().bind()
        val fields = "summary,issuetype,status,${pointsFields.joinToString(",")},${sprintField().bind()},created,updated,resolutiondate,assignee,reporter,comment,issuelinks"
        val issues = mutableListOf<IssueJson>()
        var nextPageToken: String? = null
        var pages = 0
        // /rest/api/3/search was removed by Atlassian (410): the enhanced search paginates by token.
        do {
            val page = get(
                "/rest/api/3/search/jql",
                buildMap {
                    put("jql", jql)
                    put("fields", fields)
                    put("expand", "changelog")
                    put("maxResults", PAGE.toString())
                    nextPageToken?.let { put("nextPageToken", it) }
                },
                notFound = "search",
            ).bind().decodeJira<IssuePageJson>("search").bind()
            issues += page.issues
            nextPageToken = page.nextPageToken?.takeIf { !page.isLast && page.issues.isNotEmpty() }
            pages++
        } while (nextPageToken != null && pages < MAX_PAGES)
        val tickets = issues.mapNotNull { issue ->
            issue.toTicket(pointsFields, me).fold({ error -> log.warn { what = "issue skipped"; where = issue.key; why = error.message }; null }, { it })
        }
        log.debug { what = "tickets fetched"; where = "search"; who = me.login; metadata("count" to tickets.size, "skipped" to issues.size - tickets.size) }
        tickets
    }

    // The "Sprint" field id differs per site in theory; ask once, fall back to the usual id.
    private suspend fun sprintField(): Either<IssueTrackerError, String> =
        fields().map { fields -> fields.firstOrNull { it.schema?.custom == SPRINT_FIELD_TYPE }?.id ?: DEFAULT_SPRINT_FIELD }

    // The configured field first, then every numeric field named like story points ("Story
    // Points" on company-managed projects, "Story point estimate" on team-managed ones).
    private suspend fun pointsFields(): Either<IssueTrackerError, List<String>> = fields().map { fields ->
        (listOf(storyPointsField) + fields.filter { it.schema?.type == "number" && it.name.contains("story point", ignoreCase = true) }.map { it.id }).distinct()
    }

    private suspend fun fields(): Either<IssueTrackerError, List<FieldJson>> = either {
        cachedFields ?: run {
            val body = get("/rest/api/3/field", notFound = "fields").bind()
            Either.catch { jiraJson.decodeFromString<List<FieldJson>>(body) }.getOrNull().orEmpty().also { cachedFields = it }
        }
    }

    private suspend fun get(path: String, params: Map<String, String> = emptyMap(), notFound: String): Either<IssueTrackerError, String> = either {
        val authorization = authorization().bind()
        val response: HttpResponse = Either.catch {
            http.get(base + path) {
                headers {
                    append(HttpHeaders.Authorization, authorization)
                    append(HttpHeaders.Accept, "application/json")
                }
                params.forEach { (name, value) -> parameter(name, value) }
            }
        }.mapLeft { IssueTrackerError.Network(it.message ?: it::class.simpleName.orEmpty()) }.bind()
        when (response.status.value) {
            in 200..299 -> Either.catch { response.bodyAsText() }.mapLeft { IssueTrackerError.Network(it.message ?: "cannot read body") }.bind()
            401, 403 -> raise(IssueTrackerError.Unauthorized)
            429 -> raise(IssueTrackerError.RateLimited(response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.seconds))
            404 -> raise(IssueTrackerError.NotFound(notFound))
            400 -> raise(IssueTrackerError.Rejected(rejectionReason(response)))
            else -> raise(IssueTrackerError.Network("HTTP ${response.status.value}"))
        }
    }

    // Jira explains a 400 in `errorMessages`; that text is worth more than the status code.
    private suspend fun rejectionReason(response: HttpResponse): String {
        val body = Either.catch { response.bodyAsText() }.getOrNull().orEmpty()
        val messages = Either.catch { jiraJson.decodeFromString<RejectionJson>(body) }.getOrNull()
            ?.let { it.errorMessages + it.errors.values }.orEmpty().filter { it.isNotBlank() }
        return messages.joinToString(" ").ifBlank { "HTTP 400" }
    }

    private suspend fun authorization(): Either<IssueTrackerError, String> = either {
        val value = credentials()?.trim().orEmpty()
        ensure(value.isNotEmpty()) { IssueTrackerError.Unauthorized }
        if (value.contains(':')) "Basic ${Base64.getEncoder().encodeToString(value.toByteArray())}" else "Bearer $value"
    }

    private companion object {
        const val PAGE = 50
        const val MAX_PAGES = 10
        const val SPRINT_FIELD_TYPE = "com.pyxis.greenhopper.jira:gh-sprint"
        const val DEFAULT_SPRINT_FIELD = "customfield_10020"
    }
}
