package io.kodeline.infrastructure.github

import arrow.core.right
import io.kodeline.core.process.CommandResult
import io.kodeline.testing.ScriptedCommandRunner
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf

internal object Fixtures {
    fun load(name: String): String = Fixtures::class.java.getResource("/fixtures/$name.json")!!.readText()

    // Routes a GraphQL request to the recorded envelope by what it asks for.
    fun route(queryOrBody: String): String = when {
        queryOrBody.contains("reviewed-by:") -> load("reviewed")
        queryOrBody.contains("author:") -> load("authored")
        else -> load("viewer")
    }

    fun mockHttp(): HttpClient = HttpClient(
        MockEngine { request ->
            respond(
                content = route((request.body as TextContent).text),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        },
    )

    fun scriptedGh(): ScriptedCommandRunner = ScriptedCommandRunner { command ->
        CommandResult(0, route(command.firstOrNull { it.startsWith("q=") }.orEmpty()), "").right()
    }
}
