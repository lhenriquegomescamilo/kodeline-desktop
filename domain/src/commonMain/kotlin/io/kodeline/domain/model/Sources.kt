package io.kodeline.domain.model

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

// How a missing CLI can be installed on this machine (Homebrew today).
data class CliInstaller(val name: String, val command: List<String>) {
    val commandLine: String get() = command.joinToString(" ")
}

// Everything jira-cli's non-interactive `init` needs; the token never leaves the secret store
// except as an environment variable of the jira process.
data class JiraCliSetup(val server: String, val login: String, val apiToken: String, val project: String, val board: String) {
    val isComplete: Boolean get() = listOf(server, login, apiToken, project, board).all { it.isNotBlank() }
}

// A Jira project ("space"): boards belong to one.
data class JiraProject(val key: String, val name: String) {
    val label: String get() = if (name.isBlank() || name == key) key else "$key · $name"
}

// projectKey is known through the API (board location); jira-cli's listing does not print it.
data class JiraBoard(val id: BoardId, val name: String, val type: String, val projectKey: String? = null) {
    val label: String get() = listOfNotNull(name, projectKey, type.takeIf { it.isNotBlank() }).joinToString(" · ")
}

sealed interface CliAuth {
    data class Authenticated(val login: String) : CliAuth
    data object NotAuthenticated : CliAuth
}
