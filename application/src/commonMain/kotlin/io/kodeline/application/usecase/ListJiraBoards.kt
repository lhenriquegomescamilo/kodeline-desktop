package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.kodeline.application.port.IntegrationPortResolver
import io.kodeline.application.readmodel.JiraBoardTree
import io.kodeline.application.readmodel.JiraProjectNode
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.error.ValidationError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.port.SecretStore

// Projects and boards the account can see, before anything is saved, grouped project -> boards
// so the user browses a tree instead of guessing keys and names. A blank token means "the one
// already in the keychain".
class ListJiraBoards(private val resolver: IntegrationPortResolver, private val secrets: SecretStore) {
    suspend operator fun invoke(server: String, login: String, apiToken: String): Either<DomainError, JiraBoardTree> = either {
        ensure(server.isNotBlank() && login.isNotBlank()) { ValidationError.Inconsistent("site and email are required") }
        val token = apiToken.trim().ifBlank { storedJiraToken(secrets).bind() }
        val port = resolver.issueTracker(IntegrationSettings(SourceSystem.Jira, accessMethod = AccessMethod.Api, instanceUrl = normaliseServer(server)), "${login.trim()}:$token")
        val projects = port.projects().mapLeft(SyncError::IssueTracker).bind()
        val boards = port.boards(null).mapLeft(SyncError::IssueTracker).bind()

        val byKey = boards.filter { !it.projectKey.isNullOrBlank() }.groupBy { it.projectKey.orEmpty() }
        val known = projects.associateBy { it.key }
        // A board of a project the listing did not return (archived, restricted) still gets a node.
        val nodes = (known.keys + byKey.keys).map { key -> JiraProjectNode(known[key] ?: JiraProject(key, key), byKey[key].orEmpty().sortedBy { it.name }) }
            .filter { it.boards.isNotEmpty() }
            .sortedWith(compareBy({ it.project.name.lowercase() }, { it.project.key }))
        JiraBoardTree(nodes, boards.filter { it.projectKey.isNullOrBlank() }.sortedBy { it.name })
    }
}
