package com.perf.infrastructure.persistence

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perf.domain.model.Appearance
import com.perf.domain.model.Theme
import com.perf.domain.model.Language
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.sql.DriverManager
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.io.path.createTempDirectory

// A database written by version 1 of the schema must open on the current version with its data.
class MigrationSpec : BehaviorSpec({
    Given("a version 1 database with saved settings") {
        val dir = createTempDirectory("perf-migration")
        afterSpec { dir.toFile().deleteRecursively() }
        val path = dir.resolve("perf.db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        JdbcSqliteDriver(url, Properties()).use { driver ->
            driver.execute(null, "CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, sprint_length_days INTEGER NOT NULL, count_reviews INTEGER NOT NULL, link_by_key INTEGER NOT NULL, count_unpointed INTEGER NOT NULL, first_response_target_hours INTEGER NOT NULL, frequency_minutes INTEGER NOT NULL, prefer_cli INTEGER NOT NULL)", 0)
            driver.execute(null, "CREATE TABLE integration_settings (source TEXT NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL, access_method TEXT NOT NULL, organisation TEXT NOT NULL, instance_url TEXT NOT NULL, board_id TEXT, story_points_field TEXT NOT NULL, token_expires_at INTEGER)", 0)
            driver.execute(null, "CREATE TABLE ticket (ticket_key TEXT NOT NULL PRIMARY KEY, summary TEXT NOT NULL, ticket_type TEXT NOT NULL, status TEXT NOT NULL, story_points INTEGER, sprint_id TEXT, assignee TEXT NOT NULL, created_at INTEGER NOT NULL, started_at INTEGER, done_at INTEGER)", 0)
            driver.execute(null, "INSERT INTO settings VALUES (1, 7, 1, 1, 0, 8, 30, 1)", 0)
            driver.execute(null, "INSERT INTO ticket VALUES ('CUS-1', 'Old ticket', 'Story', 'ToDo', 3, NULL, 'acc-1', 1757000000000, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO integration_settings VALUES ('GitLab', 1, 'Cli', 'kodeline', 'https://gitlab.com', NULL, 'customfield_10016', NULL)", 0)
            driver.execute(null, "PRAGMA user_version = 1", 0)
        }

        When("opened with the current schema") {
            val database = PerfDatabaseFactory.open(path).shouldBeRight()
            val settings = SqlDelightSettingsRepository(database).load().shouldBeRight()
            val ticket = SqlDelightTicketRepository(database).all().shouldBeRight().single()
            Then("the migrations add appearance, language and theme with their defaults and keep every value") {
                settings.metrics.sprintLengthDays shouldBe 7
                settings.sync.frequencyMinutes shouldBe 30
                settings.appearance shouldBe Appearance.System
                settings.language shouldBe Language.System
                settings.theme shouldBe Theme.Default
                settings.integration(com.perf.domain.model.SourceSystem.GitLab).organisation shouldBe "kodeline"
                ticket.isMine shouldBe true
                DriverManager.getConnection(url).use { connection ->
                    connection.createStatement().executeQuery("PRAGMA user_version").use { rs -> rs.next(); rs.getInt(1) shouldBe 6 }
                }
            }
        }
    }
})
