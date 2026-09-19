package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.perf.application.port.IntegrationPortResolver
import com.perf.domain.error.DomainError
import com.perf.domain.error.SyncError
import com.perf.domain.error.ValidationError
import com.perf.domain.model.JiraBoard

// Every board the account can see, before anything is saved: the user picks one instead of
// guessing a project key and a board name.
class ListJiraBoards(private val resolver: IntegrationPortResolver) {
    suspend operator fun invoke(server: String, login: String, apiToken: String): Either<DomainError, List<JiraBoard>> = either {
        ensure(server.isNotBlank() && login.isNotBlank() && apiToken.isNotBlank()) { ValidationError.Inconsistent("site, email and API token are required") }
        resolver.issueTrackerApi(normaliseServer(server), "${login.trim()}:${apiToken.trim()}").boards(null)
            .mapLeft(SyncError::IssueTracker).bind()
            .sortedWith(compareBy({ it.projectKey.orEmpty() }, { it.name }))
    }
}
