package com.perf.domain.model

enum class SourceSystem { GitHub, GitLab, Jira }

enum class AccessMethod { Api, Cli }

data class SourceIdentity(val source: SourceSystem, val externalId: String, val login: String)

data class RepositoryRef(val source: SourceSystem, val namespace: String, val name: String) {
    val fullName: String get() = "$namespace/$name"
}

data class MergeRequestRef(val repository: RepositoryRef, val number: Int)

enum class CliToolName(val command: String, val source: SourceSystem) {
    Gh("gh", SourceSystem.GitHub),
    Glab("glab", SourceSystem.GitLab),
    Jira("jira", SourceSystem.Jira),
}

data class CliTool(val name: CliToolName, val version: String, val path: String)

sealed interface CliAuth {
    data class Authenticated(val login: String) : CliAuth
    data object NotAuthenticated : CliAuth
}
