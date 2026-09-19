package com.perf.infrastructure.persistence

import com.perf.domain.dsl.sprint
import com.perf.domain.error.IssueTrackerError
import com.perf.domain.error.PersistenceError
import com.perf.domain.error.SecretStoreError
import com.perf.domain.error.SourceControlError
import com.perf.domain.error.SyncError
import com.perf.domain.model.CliToolName
import com.perf.domain.model.RepositoryRef
import com.perf.domain.model.SourceSystem
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.time.Duration.Companion.seconds

class PersistenceSpec : BehaviorSpec({
    Given("a database path inside a directory that does not exist yet") {
        val dir = createTempDirectory("perf-db")
        afterSpec { dir.toFile().deleteRecursively() }
        val path = dir.resolve("nested/perf.db")

        When("opened, written, closed and reopened") {
            val first = PerfDatabaseFactory.open(path).shouldBeRight()
            SqlDelightSprintRepository(first).upsertAll(listOf(sprint { id = "S1" })).shouldBeRight()
            val second = PerfDatabaseFactory.open(path).shouldBeRight()
            Then("the file exists and the data survives") {
                path.exists() shouldBe true
                SqlDelightSprintRepository(second).all().shouldBeRight() shouldHaveSize 1
            }
        }
    }

    Given("every SyncError variant") {
        val errors = listOf(
            SyncError.SourceControl(SourceControlError.Unauthorized),
            SyncError.SourceControl(SourceControlError.RateLimited(30.seconds)),
            SyncError.SourceControl(SourceControlError.RateLimited(null)),
            SyncError.SourceControl(SourceControlError.NotFound(RepositoryRef(SourceSystem.GitLab, "argo|rock", "pay\\ments"))),
            SyncError.SourceControl(SourceControlError.Network("timeout | after 30s")),
            SyncError.SourceControl(SourceControlError.CliNotInstalled(CliToolName.Gh)),
            SyncError.SourceControl(SourceControlError.CliFailed(CliToolName.Glab, 2, "error: not logged in")),
            SyncError.SourceControl(SourceControlError.Parse("unexpected token")),
            SyncError.IssueTracker(IssueTrackerError.Unauthorized),
            SyncError.IssueTracker(IssueTrackerError.RateLimited(5.seconds)),
            SyncError.IssueTracker(IssueTrackerError.NotFound("board 12")),
            SyncError.IssueTracker(IssueTrackerError.Network("dns")),
            SyncError.IssueTracker(IssueTrackerError.CliNotInstalled(CliToolName.Jira)),
            SyncError.IssueTracker(IssueTrackerError.CliFailed(CliToolName.Jira, 1, "")),
            SyncError.IssueTracker(IssueTrackerError.Parse("bad json")),
            SyncError.IssueTracker(IssueTrackerError.Rejected("No project could be found with key 'CUS'.")),
            SyncError.Persistence(PersistenceError.Storage("disk full")),
            SyncError.Persistence(PersistenceError.NotFound("sprint")),
            SyncError.Secrets(SecretStoreError.Unavailable("keychain locked")),
            SyncError.Secrets(SecretStoreError.Denied),
            SyncError.NotConfigured("no board"),
        )
        Then("each round-trips through the codec, escapes included") {
            errors.forEach { error -> SyncErrorCodec.decode(SyncErrorCodec.encode(error)) shouldBe error }
        }
        Then("garbage decodes to null instead of throwing") {
            SyncErrorCodec.decode("Nope|x") shouldBe null
            SyncErrorCodec.decode("") shouldBe null
        }
    }
})
