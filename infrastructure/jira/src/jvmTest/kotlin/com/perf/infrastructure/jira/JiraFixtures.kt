package com.perf.infrastructure.jira

import arrow.core.left
import com.perf.core.process.CommandFailure
import com.perf.testing.ScriptedCommandRunner
import com.perf.testing.ScriptedCommandRunner.Companion.failed
import com.perf.testing.ScriptedCommandRunner.Companion.ok
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

internal fun fixture(name: String): String = JiraRestIssueTracker::class.java.getResource("/fixtures/$name")!!.readText()

// Recorded Jira Cloud responses, routed by path.
internal fun mockJiraHttp(): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        val body = when {
            path == "/rest/api/3/myself" -> fixture("myself.json")
            path == "/rest/api/3/project/search" -> fixture("projects.json")
            path == "/rest/agile/1.0/board" && request.url.parameters["projectKeyOrId"] == "PT" -> fixture("boards.json")
            path == "/rest/agile/1.0/board" && request.url.parameters["projectKeyOrId"] == "CUS" -> return@MockEngine respond(fixture("rejected.json"), HttpStatusCode.BadRequest, headersOf(HttpHeaders.ContentType, "application/json"))
            path == "/rest/agile/1.0/board" && request.url.parameters["projectKeyOrId"] == null && request.url.parameters["startAt"] == "0" -> fixture("boards-all-1.json")
            path == "/rest/agile/1.0/board" && request.url.parameters["projectKeyOrId"] == null && request.url.parameters["startAt"] == "50" -> fixture("boards-all-2.json")
            path == "/rest/agile/1.0/board/12/sprint" -> fixture("board-12-sprints.json")
            path == "/rest/agile/1.0/sprint/23/issue" -> fixture("sprint-23-issues.json")
            path == "/rest/agile/1.0/sprint/24/issue" -> fixture("sprint-24-issues.json")
            path == "/rest/api/3/field" -> fixture("fields.json")
            path == "/rest/api/3/search/jql" && request.url.parameters["jql"]?.contains("acc-1") == true && request.url.parameters["fields"]?.contains("customfield_10020") == true -> fixture("search-my-issues.json")
            else -> null
        }
        if (body == null) respond("{}", HttpStatusCode.NotFound) else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    },
) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
}

// Recorded jira-cli output, routed by arguments.
internal fun scriptedJiraCli(): ScriptedCommandRunner = ScriptedCommandRunner { command ->
    val args = command.drop(1)
    when {
        args == listOf("me") -> ok(fixture("cli-me.txt"))
        args == listOf("project", "list") -> ok(fixture("cli-project-list.txt"))
        args == listOf("board", "list", "-p", "PT") || args == listOf("board", "list") -> ok(fixture("cli-board-list.txt"))
        args == listOf("sprint", "list", "--table", "--plain", "--no-headers") -> ok(fixture("cli-sprint-list.txt"))
        args.take(3) == listOf("sprint", "list", "23") -> ok(fixture("cli-sprint-23-keys.txt"))
        args.take(3) == listOf("sprint", "list", "24") -> ok(fixture("cli-sprint-24-keys.txt"))
        args.take(2) == listOf("issue", "view") && args.last() == "--raw" -> ok(fixture("issue-${args[2]}.json"))
        args.take(3) == listOf("issue", "list", "-aluis@example.com") && "-q" in args -> ok(fixture("cli-my-keys.txt"))
        args.take(3) == listOf("issue", "list", "-aluis@example.com") -> ok("PT-1203\n")
        else -> failed(1, "unexpected: ${command.joinToString(" ")}")
    }
}

internal fun missingJiraCli(): ScriptedCommandRunner = ScriptedCommandRunner { CommandFailure.NotFound("jira").left() }
