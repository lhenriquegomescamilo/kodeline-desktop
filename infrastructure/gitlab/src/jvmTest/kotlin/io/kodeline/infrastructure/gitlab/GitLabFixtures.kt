package io.kodeline.infrastructure.gitlab

import io.kodeline.testing.ScriptedCommandRunner
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

// Recorded GitLab v4 responses keyed by path; the REST and CLI specs route through the same table.
object GitLabFixtures {
    fun load(name: String): String = checkNotNull(javaClass.getResource("/fixtures/$name.json")) { "fixture $name" }.readText()

    fun route(path: String, query: String): String? {
        val clean = path.removePrefix("/api/v4/").removePrefix("/")
        return when {
            clean == "user" -> "user"
            clean == "groups/kodeline/merge_requests" && "author_username=lcamilo" in query -> "mrs_authored"
            clean == "groups/kodeline/merge_requests" && "reviewer_username=lcamilo" in query -> "mrs_reviewed"
            clean.startsWith("projects/42/repository/commits/") -> "commit_" + clean.substringAfterLast('/')
            clean.startsWith("projects/42/merge_requests/") -> "mr_" + clean.removePrefix("projects/42/merge_requests/").replace('/', '_')
            else -> null
        }?.let(::load)
    }

    fun restClient(): HttpClient = HttpClient(
        MockEngine { request ->
            val body = route(request.url.encodedPath, request.url.encodedQuery)
            if (body == null) respond("not found", HttpStatusCode.NotFound) else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )

    fun cliRunner(): ScriptedCommandRunner = ScriptedCommandRunner { command ->
        val target = command.getOrNull(2).orEmpty()
        val body = route(target.substringBefore('?'), target.substringAfter('?', ""))
        if (body == null) ScriptedCommandRunner.failed(1, "glab: 404 Not Found") else ScriptedCommandRunner.ok(body)
    }
}
