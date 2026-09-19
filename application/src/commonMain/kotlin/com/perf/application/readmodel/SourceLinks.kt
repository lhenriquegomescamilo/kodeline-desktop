package com.perf.application.readmodel

import com.perf.domain.model.MergeRequestRef
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.TicketKey

// Web links derived from the reference and the configured instance: GitHub is always
// github.com, GitLab and Jira use the instance / site from the settings.
object SourceLinks {
    fun mergeRequest(ref: MergeRequestRef, settings: Settings): String? = when (ref.repository.source) {
        SourceSystem.GitHub -> "https://github.com/${ref.repository.fullName}/pull/${ref.number}"
        SourceSystem.GitLab -> "${settings.integration(SourceSystem.GitLab).instanceUrl.ifBlank { "https://gitlab.com" }.trimEnd('/')}/${ref.repository.fullName}/-/merge_requests/${ref.number}"
        SourceSystem.Jira -> null
    }

    fun ticket(key: TicketKey, settings: Settings): String? =
        settings.integration(SourceSystem.Jira).instanceUrl.takeIf { it.isNotBlank() }?.let { "${it.trimEnd('/')}/browse/${key.value}" }
}
