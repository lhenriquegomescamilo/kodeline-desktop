package io.kodeline.infrastructure.persistence

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.Language
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.sql.DriverManager
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.io.path.createTempDirectory

// A database written by version 1 of the schema must open on the current version with its data.
class MigrationSpec : BehaviorSpec({
    Given("a version 1 database with saved settings") {
        val dir = createTempDirectory("kodeline-migration")
        afterSpec { dir.toFile().deleteRecursively() }
        val path = dir.resolve("kodeline.db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        JdbcSqliteDriver(url, Properties()).use { driver ->
            driver.execute(null, "CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, sprint_length_days INTEGER NOT NULL, count_reviews INTEGER NOT NULL, link_by_key INTEGER NOT NULL, count_unpointed INTEGER NOT NULL, first_response_target_hours INTEGER NOT NULL, frequency_minutes INTEGER NOT NULL, prefer_cli INTEGER NOT NULL)", 0)
            driver.execute(null, "CREATE TABLE integration_settings (source TEXT NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL, access_method TEXT NOT NULL, organisation TEXT NOT NULL, instance_url TEXT NOT NULL, board_id TEXT, story_points_field TEXT NOT NULL, token_expires_at INTEGER)", 0)
            driver.execute(null, "CREATE TABLE ticket (ticket_key TEXT NOT NULL PRIMARY KEY, summary TEXT NOT NULL, ticket_type TEXT NOT NULL, status TEXT NOT NULL, story_points INTEGER, sprint_id TEXT, assignee TEXT NOT NULL, created_at INTEGER NOT NULL, started_at INTEGER, done_at INTEGER)", 0)
            driver.execute(null, "CREATE TABLE contribution (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, developer_id TEXT NOT NULL, source TEXT NOT NULL, namespace TEXT NOT NULL, repo_name TEXT NOT NULL, occurred_at INTEGER NOT NULL, sha TEXT, message TEXT, branch TEXT, lines_added INTEGER, lines_removed INTEGER, number INTEGER, title TEXT, source_branch TEXT, mr_state TEXT, opened_at INTEGER, merged_at INTEGER, commits_count INTEGER, review_rounds INTEGER, linked_ticket TEXT, mr_number INTEGER, author_of_mr TEXT, outcome TEXT, comments_count INTEGER, requested_at INTEGER, submitted_at INTEGER)", 0)
            driver.execute(null, "INSERT INTO settings VALUES (1, 7, 1, 1, 0, 8, 30, 1)", 0)
            driver.execute(null, "INSERT INTO contribution (id, kind, developer_id, source, namespace, repo_name, occurred_at, lines_added, lines_removed, number, title, source_branch, mr_state, opened_at, merged_at, commits_count, review_rounds) VALUES ('gitlab:acme/api!7', 'MergeRequest', 'acc-1', 'GitLab', 'acme', 'api', 1757000000000, 12, 3, 7, 'Old merge request', 'feature/old', 'Merged', 1756900000000, 1757000000000, 1, 1)", 0)
            driver.execute(null, "INSERT INTO ticket VALUES ('CUS-1', 'Old ticket', 'Story', 'ToDo', 3, NULL, 'acc-1', 1757000000000, NULL, NULL)", 0)
            driver.execute(null, "INSERT INTO integration_settings VALUES ('GitLab', 1, 'Cli', 'kodeline', 'https://gitlab.com', NULL, 'customfield_10016', NULL)", 0)
            driver.execute(null, "PRAGMA user_version = 1", 0)
        }

        When("opened with the current schema") {
            val database = KodelineDatabaseFactory.open(path).shouldBeRight()
            val settings = SqlDelightSettingsRepository(database).load().shouldBeRight()
            val ticket = SqlDelightTicketRepository(database).all().shouldBeRight().single()
            val mergeRequest = SqlDelightContributionRepository(database).recent(1).shouldBeRight().single().shouldBeInstanceOf<Contribution.MergeRequest>()
            Then("the migrations add appearance, translucency (on), language, theme, cloud sending (off), files changed the ticket and merge request detail tables and the account's metrics, with their defaults, and keep every value") {
                settings.metrics.sprintLengthDays shouldBe 7
                settings.sync.frequencyMinutes shouldBe 30
                settings.appearance shouldBe Appearance.System
                settings.translucency shouldBe io.kodeline.domain.model.TranslucencySettings()
                settings.language shouldBe Language.System
                settings.theme shouldBe Theme.Default
                settings.cloud shouldBe io.kodeline.domain.model.CloudSettings()
                settings.integration(io.kodeline.domain.model.SourceSystem.GitLab).organisation shouldBe "kodeline"
                ticket.isMine shouldBe true
                ticket.comments shouldBe emptyList()
                ticket.links shouldBe emptyList()
                mergeRequest.linesChanged.total shouldBe 15
                mergeRequest.filesChanged shouldBe 0
                mergeRequest.commentsCount shouldBe 0
                mergeRequest.comments shouldBe emptyList()
                mergeRequest.files shouldBe emptyList()
                SqlDelightCloudMetricsRepository(database).heldIds().shouldBeRight() shouldBe emptySet()
                settings.updates shouldBe io.kodeline.domain.model.UpdateSettings()
                SqlDelightPendingUpdateRepository(database).load().shouldBeRight() shouldBe null
                DriverManager.getConnection(url).use { connection ->
                    connection.createStatement().executeQuery("PRAGMA user_version").use { rs -> rs.next(); rs.getInt(1) shouldBe 15 }
                }
            }
        }
    }

    Given("a version 10 database, from when the default server was staging") {
        val dir = createTempDirectory("kodeline-migration-v10")
        afterSpec { dir.toFile().deleteRecursively() }

        // The current schema, taken back to v10 as it was: settings on staging, maybe an account.
        fun v10(name: String, signedIn: Boolean): java.nio.file.Path {
            val path = dir.resolve(name)
            KodelineDatabaseFactory.open(path).shouldBeRight()
            JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}", Properties()).use { driver ->
                driver.execute(null, "INSERT OR REPLACE INTO settings (id, sprint_length_days, count_reviews, link_by_key, count_unpointed, first_response_target_hours, frequency_minutes, cloud_api_url) VALUES (1, 14, 1, 1, 0, 8, 30, 'https://api-stg.kodeline.io')", 0)
                if (signedIn) driver.execute(null, "INSERT INTO cloud_account VALUES (1, 'dev-1', 'luis@example.com', 'Luís')", 0)
                driver.execute(null, "DROP TABLE cloud_metrics", 0)
                driver.execute(null, "DROP TABLE pending_update", 0)
                driver.execute(null, "PRAGMA user_version = 10", 0)
            }
            return path
        }

        Then("without a session it moves to the production server") {
            val database = KodelineDatabaseFactory.open(v10("signed-out.db", signedIn = false)).shouldBeRight()
            SqlDelightSettingsRepository(database).load().shouldBeRight().cloud.apiUrl shouldBe "https://api.kodeline.io"
        }
        Then("with a session it stays on the server that session belongs to") {
            val database = KodelineDatabaseFactory.open(v10("signed-in.db", signedIn = true)).shouldBeRight()
            SqlDelightSettingsRepository(database).load().shouldBeRight().cloud.apiUrl shouldBe "https://api-stg.kodeline.io"
        }
    }
})
