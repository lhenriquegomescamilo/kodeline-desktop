package com.perf.infrastructure.jira

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.perf.domain.error.IssueTrackerError
import com.perf.domain.model.CommentId
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.SourceIdentity
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintState
import com.perf.domain.model.SprintWindow
import com.perf.domain.model.StoryPoints
import com.perf.domain.model.Ticket
import com.perf.domain.model.TicketComment
import com.perf.domain.model.TicketKey
import com.perf.domain.model.TicketLink
import com.perf.domain.model.TicketRole
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

// Jira JSON shared by the REST adapter and the CLI adapter (`jira issue view --raw` returns the
// same issue document the REST API does).

internal val jiraJson = Json { ignoreUnknownKeys = true; isLenient = true }

@Serializable
internal data class MyselfJson(val accountId: String, val emailAddress: String? = null, val displayName: String? = null) {
    fun toIdentity() = SourceIdentity(SourceSystem.Jira, accountId, emailAddress ?: displayName ?: accountId)
}

@Serializable
internal data class BoardPageJson(val values: List<BoardJson> = emptyList(), val isLast: Boolean = true)

@Serializable
internal data class BoardJson(val id: Long, val name: String, val type: String = "", val location: BoardLocationJson? = null)

@Serializable
internal data class BoardLocationJson(val projectKey: String? = null)

@Serializable
internal data class ProjectPageJson(val values: List<ProjectJson> = emptyList(), val isLast: Boolean = true)

@Serializable
internal data class ProjectJson(val key: String, val name: String = "")

@Serializable
internal data class RejectionJson(val errorMessages: List<String> = emptyList(), val errors: Map<String, String> = emptyMap())

@Serializable
internal data class SprintPageJson(val values: List<SprintJson> = emptyList(), val isLast: Boolean = true)

@Serializable
internal data class SprintJson(val id: Long, val name: String, val state: String, val startDate: String? = null, val endDate: String? = null)

@Serializable
internal data class IssuePageJson(val issues: List<IssueJson> = emptyList(), val total: Int? = null, val isLast: Boolean = true, val nextPageToken: String? = null)

@Serializable
internal data class FieldJson(val id: String, val name: String = "", val schema: FieldSchemaJson? = null)

@Serializable
internal data class FieldSchemaJson(val type: String? = null, val custom: String? = null)

@Serializable
internal data class IssueJson(val key: String, val fields: JsonObject = JsonObject(emptyMap()), val changelog: ChangelogJson? = null)

@Serializable
internal data class ChangelogJson(val histories: List<HistoryJson> = emptyList())

@Serializable
internal data class HistoryJson(val created: String, val items: List<ItemJson> = emptyList())

@Serializable
internal data class ItemJson(val field: String? = null, @SerialName("toString") val target: String? = null)

internal inline fun <reified T> String.decodeJira(what: String): Either<IssueTrackerError, T> =
    Either.catch { jiraJson.decodeFromString<T>(this) }.mapLeft { IssueTrackerError.Parse("$what: ${it.message ?: it::class.simpleName}") }

// Jira Cloud writes `2026-09-01T08:00:00.000+0000`; ISO needs the colon in the offset.
internal fun parseJiraInstant(text: String): Instant? =
    Either.catch { Instant.parse(text.trim().replace(OFFSET_WITHOUT_COLON) { "${it.groupValues[1]}:${it.groupValues[2]}" }) }.getOrNull()

private val OFFSET_WITHOUT_COLON = Regex("""([+-]\d{2})(\d{2})$""")

private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.double(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull

internal val JsonObject.statusCategory: String? get() = obj("status")?.obj("statusCategory")?.string("key")
internal fun JsonObject.storyPoints(field: String): Int? = double(field)?.toInt()
// Sites carry "Story Points" (company-managed) or "Story point estimate" (team-managed) under
// different ids: the configured field comes first, the discovered ones fill the gaps.
internal fun JsonObject.storyPoints(fields: List<String>): Int? = fields.firstNotNullOfOrNull { storyPoints(it) }
internal val IssueJson.assigneeAccountId: String? get() = fields.obj("assignee")?.string("accountId")

// A Jira person is me by account id, or by e-mail when the CLI only knows my login.
private fun JsonObject?.isMe(me: SourceIdentity): Boolean =
    this != null && (string("accountId") == me.externalId || string("accountId") == me.login || string("emailAddress") == me.login)

// My part in the issue: assigned, reported, or commented by me (the comments the search returned).
internal fun IssueJson.roles(me: SourceIdentity): Set<TicketRole> = buildSet {
    if (fields.obj("assignee").isMe(me)) add(TicketRole.Assignee)
    if (fields.obj("reporter").isMe(me)) add(TicketRole.Reporter)
    val comments = fields.obj("comment")?.get("comments") as? JsonArray
    if (comments?.any { (it as? JsonObject)?.obj("author").isMe(me) } == true) add(TicketRole.Commenter)
}
// Everyone's comments the issue came with. Bodies are plain text (API v2, Jira Server) or an
// Atlassian document (API v3, jira-cli on Cloud): its text leaves joined, whitespace folded.
internal val IssueJson.ticketComments: List<TicketComment> get() =
    (fields.obj("comment")?.get("comments") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { comment ->
        val id = comment.string("id") ?: return@mapNotNull null
        val at = comment.string("created")?.let(::parseJiraInstant) ?: return@mapNotNull null
        TicketComment(CommentId(id), comment.obj("author")?.string("displayName").orEmpty(), at, comment["body"].plainText().excerpt())
    }

// Issue links read from this issue's side: the outward wording when it points out ("blocks"),
// the inward one when it points here ("is blocked by").
internal val IssueJson.ticketLinks: List<TicketLink> get() =
    (fields["issuelinks"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { link ->
        val type = link.obj("type")
        val (issue, relation) = link.obj("outwardIssue")?.let { it to type?.string("outward") }
            ?: link.obj("inwardIssue")?.let { it to type?.string("inward") }
            ?: return@mapNotNull null
        val key = issue.string("key")?.let { TicketKey.of(it).getOrNull() } ?: return@mapNotNull null
        TicketLink(key, relation ?: type?.string("name").orEmpty(), issue.obj("fields")?.string("summary").orEmpty())
    }

private fun JsonElement?.plainText(): String = when (this) {
    null -> ""
    is JsonPrimitive -> contentOrNull.orEmpty()
    is JsonArray -> joinToString(" ") { it.plainText() }
    is JsonObject -> listOfNotNull(string("text") ?: obj("attrs")?.string("text"), this["content"].plainText()).joinToString(" ")
}

private fun String.excerpt(max: Int = 240): String = replace(WHITESPACE, " ").trim().let { if (it.length > max) it.take(max - 1).trimEnd() + "…" else it }

private val WHITESPACE = Regex("\\s+")

// The sprint lives in the "Sprint" custom field (an array of sprint objects, usually
// customfield_10020) or, in older responses, in a `sprint` object. Active sprint first, else
// the most recent one.
internal fun JsonObject.sprintId(): String? {
    obj("sprint")?.string("id")?.let { return it }
    val candidates = values.filterIsInstance<JsonArray>()
        .flatMap { array -> array.filterIsInstance<JsonObject>().filter { it.containsKey("boardId") || (it.containsKey("state") && it.containsKey("name")) } }
        .mapNotNull { sprint -> sprint.string("id")?.let { id -> Triple(id, sprint.string("state"), id.toLongOrNull() ?: 0L) } }
    return (candidates.firstOrNull { it.second == "active" } ?: candidates.maxByOrNull { it.third })?.first
}

// Sub-tasks roll their points into the sprint but are not tickets of their own.
internal val IssueJson.isSubtask: Boolean get() = (fields.obj("issuetype")?.get("subtask") as? JsonPrimitive)?.contentOrNull == "true"

// Statuses named like these never count as "started" or "done" in changelog heuristics.
// ponytail: changelog items carry status names, not categories; extend the sets if a
// workflow uses other names.
private val TODO_NAMES = setOf("to do", "todo", "open", "backlog", "new", "selected for development", "reopened")
private val DONE_NAMES = setOf("done", "closed", "resolved", "complete", "completed")

internal fun IssueJson.toTicket(storyPointsField: String): Either<IssueTrackerError, Ticket> = toTicket(listOf(storyPointsField))

// Without `me` the issue is taken as assigned to me (the roles the search was scoped to).
internal fun IssueJson.toTicket(storyPointsFields: List<String>, me: SourceIdentity? = null): Either<IssueTrackerError, Ticket> = either {
    fun parse(reason: String) = IssueTrackerError.Parse("issue $key: $reason")
    val ticketKey = TicketKey.of(key).mapLeft { parse(it.message) }.bind()
    val statusName = fields.obj("status")?.string("name").orEmpty()
    val status = when (fields.statusCategory) {
        "new" -> TicketStatus.ToDo
        "done" -> TicketStatus.Done
        else -> if (statusName.contains("review", ignoreCase = true)) TicketStatus.InReview else TicketStatus.InProgress
    }
    val type = when (fields.obj("issuetype")?.string("name")?.lowercase()) {
        "story" -> TicketType.Story
        "bug" -> TicketType.Bug
        else -> TicketType.Task
    }
    val points = fields.storyPoints(storyPointsFields)?.let { StoryPoints.of(it).mapLeft { e -> parse(e.message) }.bind() }
    val assignee = fields.obj("assignee")?.string("accountId")
    val createdAt = ensureNotNull(fields.string("created")?.let(::parseJiraInstant)) { parse("unreadable created date") }
    val transitions = changelog?.histories.orEmpty()
        .flatMap { history -> history.items.filter { it.field == "status" }.mapNotNull { item -> parseJiraInstant(history.created)?.let { it to item.target.orEmpty().lowercase() } } }
        .sortedBy { it.first }
    // Done issues without a resolution date happen (status moved by hand, resolution cleared):
    // fall back to the last transition into the current status, then any status change, then
    // the last update, so a real Done ticket is never dropped for lack of a timestamp.
    val doneAt = if (status == TicketStatus.Done) {
        fields.string("resolutiondate")?.let(::parseJiraInstant)
            ?: transitions.lastOrNull { (_, target) -> target == statusName.lowercase() }?.first
            ?: transitions.lastOrNull { (_, target) -> target in DONE_NAMES }?.first
            ?: transitions.lastOrNull()?.first
            ?: fields.string("updated")?.let(::parseJiraInstant)
            ?: createdAt
    } else {
        null
    }
    val startedAt = transitions.firstOrNull { (_, target) -> target !in TODO_NAMES && target !in DONE_NAMES }?.first
        ?.let { started -> if (doneAt != null && started > doneAt) doneAt else started }
        ?.let { started -> if (started < createdAt) createdAt else started }
    Ticket.of(
        key = ticketKey,
        summary = fields.string("summary").orEmpty(),
        type = type,
        status = status,
        assignee = assignee?.let(::DeveloperId),
        createdAt = createdAt,
        storyPoints = points,
        sprintId = fields.sprintId()?.let(::SprintId),
        startedAt = startedAt,
        doneAt = doneAt,
        roles = me?.let { roles(it) } ?: setOf(TicketRole.Assignee),
        comments = ticketComments,
        links = ticketLinks,
    ).mapLeft { parse(it.message) }.bind()
}

private fun IssueJson.weight(storyPointsFields: List<String>, unpointedCountsAsOne: Boolean): Int =
    fields.storyPoints(storyPointsFields) ?: if (unpointedCountsAsOne && !isSubtask) 1 else 0

// What a sprint's issue list contributes to the Sprint aggregate.
internal data class SprintIssues(val committed: Int, val delivered: Int, val keys: List<String>) {
    companion object {
        val None = SprintIssues(0, 0, emptyList())

        // With unpointedCountsAsOne (the "contar como 1" setting) an unestimated issue weighs one
        // point, sub-tasks excepted, so teams that do not estimate still get a velocity.
        fun of(issues: List<IssueJson>, storyPointsField: String, unpointedCountsAsOne: Boolean = false): SprintIssues =
            of(issues, listOf(storyPointsField), unpointedCountsAsOne)

        fun of(issues: List<IssueJson>, storyPointsFields: List<String>, unpointedCountsAsOne: Boolean): SprintIssues = SprintIssues(
            committed = issues.sumOf { it.weight(storyPointsFields, unpointedCountsAsOne) },
            delivered = issues.filter { it.fields.statusCategory == "done" }.sumOf { it.weight(storyPointsFields, unpointedCountsAsOne) },
            keys = issues.filterNot { it.isSubtask }.map { it.key },
        )
    }
}

// null when the sprint has no dates yet (a future sprint without a window).
internal fun toSprint(id: String, name: String, state: String, start: LocalDate?, end: LocalDate?, issues: SprintIssues): Either<IssueTrackerError, Sprint?> = either {
    fun parse(reason: String) = IssueTrackerError.Parse("sprint $id: $reason")
    if (start == null || end == null) return@either null
    Sprint(
        id = SprintId(id),
        name = name,
        window = SprintWindow.of(start, end).mapLeft { parse(it.message) }.bind(),
        committed = StoryPoints.of(issues.committed).mapLeft { parse(it.message) }.bind(),
        delivered = StoryPoints.of(issues.delivered).mapLeft { parse(it.message) }.bind(),
        ticketKeys = issues.keys.map { TicketKey.of(it).mapLeft { e -> parse(e.message) }.bind() }.toSet(),
        state = when (state.lowercase()) {
            "closed" -> SprintState.Closed
            "active" -> SprintState.Active
            else -> SprintState.Planned
        },
    )
}

internal fun SprintJson.toSprint(issues: SprintIssues): Either<IssueTrackerError, Sprint?> =
    toSprint(id.toString(), name, state, startDate?.toUtcDate(), endDate?.toUtcDate(), issues)

// ponytail: sprint dates are taken as UTC calendar days; a board in a far-off zone may shift a day.
internal fun String.toUtcDate(): LocalDate? = parseJiraInstant(this)?.toLocalDateTime(TimeZone.UTC)?.date
