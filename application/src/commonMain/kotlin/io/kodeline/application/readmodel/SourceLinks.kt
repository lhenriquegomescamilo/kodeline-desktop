package io.kodeline.application.readmodel

import io.kodeline.domain.model.CommentId
import io.kodeline.domain.model.CommitSha
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.TicketKey

// Web links derived from the reference and the configured instance: GitHub is always
// github.com, GitLab and Jira use the instance / site from the settings.
object SourceLinks {
    fun mergeRequest(ref: MergeRequestRef, settings: Settings): String? = when (ref.repository.source) {
        SourceSystem.GitHub -> "https://github.com/${ref.repository.fullName}/pull/${ref.number}"
        SourceSystem.GitLab -> "${gitLab(settings)}/${ref.repository.fullName}/-/merge_requests/${ref.number}"
        SourceSystem.Jira -> null
    }

    fun commit(repository: RepositoryRef, sha: CommitSha, settings: Settings): String? = when (repository.source) {
        SourceSystem.GitHub -> "https://github.com/${repository.fullName}/commit/${sha.value}"
        SourceSystem.GitLab -> "${gitLab(settings)}/${repository.fullName}/-/commit/${sha.value}"
        SourceSystem.Jira -> null
    }

    fun ticket(key: TicketKey, settings: Settings): String? = jira(settings)?.let { "$it/browse/${key.value}" }

    fun comment(key: TicketKey, id: CommentId, settings: Settings): String? = ticket(key, settings)?.let { "$it?focusedCommentId=${id.value}" }

    // The sprint report of the configured board, or the sprint's issues when no board is set.
    fun sprint(id: SprintId, settings: Settings): String? {
        val site = jira(settings) ?: return null
        val integration = settings.integration(SourceSystem.Jira)
        val board = integration.boardId?.value?.takeIf { it.isNotBlank() }
        val project = integration.organisation.takeIf { it.isNotBlank() }
        return if (board != null && project != null) "$site/jira/software/c/projects/$project/boards/$board/reports/sprint-retrospective?sprint=${id.value}"
        else "$site/issues/?jql=sprint%3D${id.value}"
    }

    private fun gitLab(settings: Settings) = settings.integration(SourceSystem.GitLab).instanceUrl.ifBlank { "https://gitlab.com" }.trimEnd('/')
    private fun jira(settings: Settings) = settings.integration(SourceSystem.Jira).instanceUrl.takeIf { it.isNotBlank() }?.trimEnd('/')
}
