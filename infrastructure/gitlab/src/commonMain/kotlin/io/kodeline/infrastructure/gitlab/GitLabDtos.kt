package io.kodeline.infrastructure.gitlab

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// GitLab REST v4 shapes, snake_case as on the wire. Only the fields the mapping reads.
internal val gitLabJson = Json { ignoreUnknownKeys = true }

@Serializable
internal data class UserDto(
    val id: Long,
    val username: String,
    val name: String? = null,
    val email: String? = null,
    val commit_email: String? = null,
    val public_email: String? = null,
)

@Serializable
internal data class UserRefDto(val username: String)

// A refused request: `error_description` and the scopes it needs for a token without the
// scope, `message` otherwise.
@Serializable
internal data class RefusalDto(val message: String? = null, val error_description: String? = null, val scope: String? = null) {
    val reason: String? get() = error_description?.let { description -> scope?.let { "$description (scope: $it)" } ?: description } ?: message
}

@Serializable
internal data class ReferencesDto(val full: String)

@Serializable
internal data class MergeRequestDto(
    val iid: Int,
    val project_id: Long,
    val title: String,
    val source_branch: String,
    val state: String,
    val created_at: String,
    val merged_at: String? = null,
    val author: UserRefDto,
    val references: ReferencesDto? = null,
    val web_url: String = "",
    val user_notes_count: Int = 0,
    // Only on the single-merge-request endpoint; "1000+" past the diff limit.
    val changes_count: String? = null,
) {
    val filesChanged: Int get() = changes_count?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
}

@Serializable
internal data class StatsDto(val additions: Int, val deletions: Int)

@Serializable
internal data class CommitDto(
    val id: String,
    val title: String,
    val author_name: String = "",
    val author_email: String = "",
    val committed_date: String,
    val stats: StatsDto? = null,
)

@Serializable
internal data class ReviewerDto(val user: UserRefDto, val state: String, val updated_at: String? = null)

@Serializable
internal data class NoteDto(
    val author: UserRefDto,
    val system: Boolean = false,
    val id: Long = 0,
    val body: String = "",
    val created_at: String = "",
    // Only on diff notes: where in the change the comment sits.
    val position: PositionDto? = null,
)

@Serializable
internal data class PositionDto(val new_path: String? = null)

@Serializable
internal data class DiffDto(val new_path: String)
