package io.kodeline.infrastructure.persistence

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import co.touchlab.sqliter.JournalMode
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.UpdateSettings
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

// The native app opens the file the JVM app left: a version 1 database (schema and data as the first
// release wrote them) comes up on the current version, every value kept.
class NativeMigrationSpec : BehaviorSpec({
    val dir = NSTemporaryDirectory() + "kodeline-native-" + NSUUID().UUIDString
    afterSpec { NSFileManager.defaultManager.removeItemAtPath(dir, null) }

    Given("a version 1 database with saved settings, a ticket, a merge request and a GitLab integration") {
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val raw = NativeSqliteDriver(
            DatabaseConfiguration(
                name = "kodeline.db",
                version = 1,
                create = {},
                upgrade = { _, _, _ -> },
                journalMode = JournalMode.DELETE,
                extendedConfig = DatabaseConfiguration.Extended(basePath = dir),
            ),
        )
        listOf(
            "CREATE TABLE settings (id INTEGER NOT NULL PRIMARY KEY, sprint_length_days INTEGER NOT NULL, count_reviews INTEGER NOT NULL, link_by_key INTEGER NOT NULL, count_unpointed INTEGER NOT NULL, first_response_target_hours INTEGER NOT NULL, frequency_minutes INTEGER NOT NULL, prefer_cli INTEGER NOT NULL)",
            "CREATE TABLE integration_settings (source TEXT NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL, access_method TEXT NOT NULL, organisation TEXT NOT NULL, instance_url TEXT NOT NULL, board_id TEXT, story_points_field TEXT NOT NULL, token_expires_at INTEGER)",
            "CREATE TABLE ticket (ticket_key TEXT NOT NULL PRIMARY KEY, summary TEXT NOT NULL, ticket_type TEXT NOT NULL, status TEXT NOT NULL, story_points INTEGER, sprint_id TEXT, assignee TEXT NOT NULL, created_at INTEGER NOT NULL, started_at INTEGER, done_at INTEGER)",
            "CREATE TABLE contribution (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, developer_id TEXT NOT NULL, source TEXT NOT NULL, namespace TEXT NOT NULL, repo_name TEXT NOT NULL, occurred_at INTEGER NOT NULL, sha TEXT, message TEXT, branch TEXT, lines_added INTEGER, lines_removed INTEGER, number INTEGER, title TEXT, source_branch TEXT, mr_state TEXT, opened_at INTEGER, merged_at INTEGER, commits_count INTEGER, review_rounds INTEGER, linked_ticket TEXT, mr_number INTEGER, author_of_mr TEXT, outcome TEXT, comments_count INTEGER, requested_at INTEGER, submitted_at INTEGER)",
            "INSERT INTO settings VALUES (1, 7, 1, 1, 0, 8, 30, 1)",
            "INSERT INTO ticket VALUES ('CUS-1', 'Old ticket', 'Story', 'ToDo', 3, NULL, 'acc-1', 1757000000000, NULL, NULL)",
            "INSERT INTO integration_settings VALUES ('GitLab', 1, 'Cli', 'kodeline', 'https://gitlab.com', NULL, 'customfield_10016', NULL)",
        ).forEach { raw.execute(null, it, 0) }
        raw.close()

        When("opened with the native factory") {
            val database = KodelineDatabaseFactory.open("$dir/kodeline.db").shouldBeRight()
            val settings = SqlDelightSettingsRepository(database).load().shouldBeRight()

            Then("every migration ran and the values stayed") {
                settings.metrics.sprintLengthDays shouldBe 7
                settings.sync.frequencyMinutes shouldBe 30
                settings.appearance shouldBe Appearance.System
                settings.translucency shouldBe io.kodeline.domain.model.TranslucencySettings()
                settings.cloud shouldBe CloudSettings()
                settings.updates shouldBe UpdateSettings()
                settings.integration(SourceSystem.GitLab).organisation shouldBe "kodeline"
                SqlDelightTicketRepository(database).all().shouldBeRight().single().summary shouldBe "Old ticket"
                SqlDelightPendingUpdateRepository(database).load().shouldBeRight() shouldBe null
            }
            Then("what it writes, in the columns later versions added, is there when it is opened again") {
                SqlDelightTicketRepository(database).upsertAll(listOf(ticket { key("CUS-2"); points(5); comment() })).shouldBeRight()
                val again = KodelineDatabaseFactory.open("$dir/kodeline.db").shouldBeRight()
                val tickets = SqlDelightTicketRepository(again).all().shouldBeRight().associateBy { it.key.value }
                tickets.keys shouldBe setOf("CUS-1", "CUS-2")
                tickets.getValue("CUS-2").comments.size shouldBe 1
            }
        }
    }
})
