package io.kodeline.testing

import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.dsl.cloudAccount
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.metricsCapture
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.dsl.ticketKey
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.CloudMetrics
import io.kodeline.domain.model.RemoteSnapshotId
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.IdempotencyKey
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.IntegrationSettings
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.model.SecretKey
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SyncLogEntry
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.domain.model.SyncSettings
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.VelocityReport
import io.kodeline.domain.port.CloudAccountRepository
import io.kodeline.domain.port.CloudMetricsRepository
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.PendingMetricsRepository
import io.kodeline.domain.port.PendingUpdateRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.SecretStore
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.SyncLogRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.port.VelocityReportRepository
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.service.VelocityCalculator
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

// Every implementation of a port passes the same contract. Each `Given` gets a fresh
// repository from the factory, so implementations never share state between scenarios.

abstract class ContributionRepositoryContract(factory: suspend () -> ContributionRepository) : BehaviorSpec({
    Given("commits, merge requests and reviews across two windows") {
        val repository = factory()
        val inside = listOf(
            commit { sha = "1111111"; on(2026, 9, 2) },
            commit { sha = "2222222"; on(2026, 9, 9) },
            mergeRequest {
                number = 1; opened(2026, 9, 3); merged(after = 1.days); title = "PAY-1 retry payments"; files = 4; comments = 3
                comment(by = "bob", text = "Why not a policy?", path = "src/Retry.kt", url = "https://example.com/1#note_2", after = 3.hours)
                comment(by = "me", text = "Done", after = 5.hours)
                changed("src/Retry.kt", "README.md")
            },
            mergeRequest { number = 2; opened(2026, 9, 5); open(); title = "Open work" },
            review { number = 1; requested(2026, 9, 4); comments = 2 },
        )
        val outside = commit { sha = "3333333"; on(2026, 8, 20) }
        val someoneElse = commit { sha = "4444444"; on(2026, 8, 25); author = "alice" }
        repository.upsertAll(inside + outside + someoneElse).shouldBeRight() shouldBe 7

        When("the same items are upserted again") {
            repository.upsertAll(inside).shouldBeRight()
            Then("they are replaced, not duplicated") {
                repository.recent(100).shouldBeRight().size shouldBe 7
            }
        }

        When("queried by the September window") {
            val window = sprint { starts(2026, 9, 1) }.window
            Then("only contributions inside it come back, newest first") {
                repository.inWindow(window).shouldBeRight().map { it.id } shouldContainExactly inside.sortedByDescending { it.occurredAt }.map { it.id }
            }
            Then("filters narrow by kind, state and text") {
                repository.inWindow(window, ContributionFilter(kinds = setOf(ContributionKind.Commit))).shouldBeRight().size shouldBe 2
                repository.inWindow(window, ContributionFilter(mergeRequestState = MergeRequestState.Merged)).shouldBeRight().size shouldBe 1
                repository.inWindow(window, ContributionFilter(text = "retry")).shouldBeRight().map { it.id } shouldContainExactly listOf(inside[2].id)
                repository.inWindow(window, ContributionFilter(sources = setOf(SourceSystem.GitHub))).shouldBeRight().shouldBeEmpty()
            }
            Then("a merge request's files and comments survive the round trip") {
                val merged = repository.inWindow(window, ContributionFilter(mergeRequestState = MergeRequestState.Merged)).shouldBeRight().single() as Contribution.MergeRequest
                merged.filesChanged shouldBe 4
                merged.commentsCount shouldBe 3
                merged.comments shouldBe inside[2].let { it as Contribution.MergeRequest }.comments
                merged.comments.map { it.excerpt to it.path } shouldBe listOf("Why not a policy?" to "src/Retry.kt", "Done" to null)
                merged.files shouldBe listOf("src/Retry.kt", "README.md")
            }
        }

        When("a merge request is upserted with other comments and files") {
            repository.upsertAll(listOf(mergeRequest { number = 1; opened(2026, 9, 3); merged(after = 1.days); title = "PAY-1 retry payments"; changed("src/Other.kt") })).shouldBeRight()
            Then("they replace the old ones") {
                val merged = repository.recent(100).shouldBeRight().filterIsInstance<Contribution.MergeRequest>().single { it.number == 1 }
                merged.comments.shouldBeEmpty()
                merged.files shouldBe listOf("src/Other.kt")
            }
        }

        When("recent items are requested") {
            Then("they are ordered by occurredAt descending, limited and filterable by developer") {
                repository.recent(2).shouldBeRight().map { it.id } shouldContainExactly listOf(inside[1].id, inside[3].id)
                val mine = repository.recent(10, ContributionFilter(involving = DeveloperId("me"))).shouldBeRight().map { it.id }
                mine.size shouldBe 6
                mine shouldNotContain someoneElse.id
            }
        }

        When("cleared") {
            repository.clear().shouldBeRight()
            Then("nothing remains") { repository.recent(10).shouldBeRight().shouldBeEmpty() }
        }
    }
})

abstract class TicketRepositoryContract(factory: suspend () -> TicketRepository) : BehaviorSpec({
    Given("tickets in two sprints") {
        val repository = factory()
        val tickets = listOf(
            ticket {
                key("PT-1"); sprint("S24"); points(5); created(2026, 9, 1); started(1.days); done(2.days)
                comment(by = "Ana", text = "Looks good", after = 5.hours); comment(by = "Eu", text = "Thanks", after = 2.hours)
                linkedTo("PT-3", relation = "blocks", summary = "Older change"); linkedTo("OPS-7")
            },
            ticket { key("PT-2"); sprint("S24"); created(2026, 9, 3); started() },
            ticket { key("PT-3"); sprint("S23"); created(2026, 8, 10); started(1.days); done(2.days) },
            ticket { key("PT-4"); created(2026, 8, 20); unassigned(); involvement(TicketRole.Reporter, TicketRole.Commenter) },
        )
        repository.upsertAll(tickets).shouldBeRight() shouldBe 4

        Then("find returns the ticket or null") {
            repository.find(ticketKey("PT-1")).shouldBeRight().shouldNotBeNull().status shouldBe TicketStatus.Done
            repository.find(ticketKey("PT-9")).shouldBeRight().shouldBeNull()
        }
        Then("my roles and a missing assignee survive the round trip") {
            val reported = repository.find(ticketKey("PT-4")).shouldBeRight().shouldNotBeNull()
            reported.assignee.shouldBeNull()
            reported.roles shouldBe setOf(TicketRole.Reporter, TicketRole.Commenter)
            reported.isMine shouldBe false
            repository.find(ticketKey("PT-1")).shouldBeRight().shouldNotBeNull().isMine shouldBe true
        }
        Then("comments (oldest first) and links survive the round trip") {
            val ticket = repository.find(ticketKey("PT-1")).shouldBeRight().shouldNotBeNull()
            ticket.comments shouldBe tickets[0].comments
            ticket.comments.map { it.excerpt } shouldBe listOf("Thanks", "Looks good")
            ticket.links shouldBe tickets[0].links
            repository.find(ticketKey("PT-2")).shouldBeRight().shouldNotBeNull().comments.shouldBeEmpty()
        }
        Then("bySprint and inWindow select the right tickets") {
            repository.bySprint(SprintId("S24")).shouldBeRight().map { it.key.value } shouldContainExactlyInAnyOrder listOf("PT-1", "PT-2")
            repository.inWindow(sprint { starts(2026, 9, 1) }.window).shouldBeRight().map { it.key.value } shouldContainExactlyInAnyOrder listOf("PT-1", "PT-2")
        }
        Then("upserting a changed ticket replaces it") {
            repository.upsertAll(listOf(ticket { key("PT-2"); sprint("S24"); created(2026, 9, 3); started(); done(1.days) })).shouldBeRight()
            repository.find(ticketKey("PT-2")).shouldBeRight().shouldNotBeNull().isDone shouldBe true
            repository.all().shouldBeRight().size shouldBe 4
        }
        Then("upserting a ticket replaces its comments and links") {
            repository.upsertAll(listOf(ticket { key("PT-1"); sprint("S24"); points(5); created(2026, 9, 1); started(1.days); done(2.days); comment(text = "Only one") })).shouldBeRight()
            val ticket = repository.find(ticketKey("PT-1")).shouldBeRight().shouldNotBeNull()
            ticket.comments.map { it.excerpt } shouldBe listOf("Only one")
            ticket.links.shouldBeEmpty()
        }
        Then("clear empties it") {
            repository.clear().shouldBeRight()
            repository.all().shouldBeRight().shouldBeEmpty()
        }
    }
})

abstract class SprintRepositoryContract(factory: suspend () -> SprintRepository) : BehaviorSpec({
    Given("three sprints stored out of order") {
        val repository = factory()
        val s22 = sprint { id = "S22"; name = "Sprint 22"; starts(2026, 8, 4); committed(30); delivered(28); closed(); tickets("PT-1", "PT-2") }
        val s23 = sprint { id = "S23"; name = "Sprint 23"; starts(2026, 8, 18); committed(32); delivered(30); closed() }
        val s24 = sprint { id = "S24"; name = "Sprint 24"; starts(2026, 9, 1); committed(36); active() }
        repository.upsertAll(listOf(s24, s22, s23)).shouldBeRight() shouldBe 3

        Then("all() is ordered by window start and round-trips every field") {
            repository.all().shouldBeRight() shouldContainExactly listOf(s22, s23, s24)
        }
        Then("find and active work") {
            repository.find(SprintId("S23")).shouldBeRight() shouldBe s23
            repository.find(SprintId("S99")).shouldBeRight().shouldBeNull()
            repository.active().shouldBeRight() shouldBe s24
        }
        Then("upsert replaces and clear empties") {
            repository.upsertAll(listOf(s24.activate().fold({ s24 }, { it }).close(io.kodeline.domain.dsl.storyPoints(34)).fold({ s24 }, { it }))).shouldBeRight()
            repository.active().shouldBeRight().shouldBeNull()
            repository.clear().shouldBeRight()
            repository.all().shouldBeRight().shouldBeEmpty()
        }
    }
})

abstract class DeveloperRepositoryContract(factory: suspend () -> DeveloperRepository) : BehaviorSpec({
    Given("an empty repository") {
        val repository = factory()
        Then("there is no developer yet") { repository.me().shouldBeRight().shouldBeNull() }
        Then("saving then reading round-trips the identities") {
            val me = developer { displayName = "Luís"; github("luis"); gitlab("lcamilo", externalId = "77"); jira("acc-1", "luis@x") }
            repository.save(me).shouldBeRight()
            repository.me().shouldBeRight() shouldBe me
            val renamed = me.rename("L.")
            repository.save(renamed).shouldBeRight()
            repository.me().shouldBeRight() shouldBe renamed
        }
    }
})

abstract class SettingsRepositoryContract(factory: suspend () -> SettingsRepository) : BehaviorSpec({
    Given("a fresh settings repository") {
        val repository = factory()
        Then("it loads the defaults") { repository.load().shouldBeRight() shouldBe Settings.Default }
        Then("every field survives a save and load") {
            val settings = Settings(
                integrations = mapOf(
                    SourceSystem.GitHub to IntegrationSettings(SourceSystem.GitHub, enabled = true, accessMethod = AccessMethod.Cli, organisation = "kodeline", tokenExpiresAt = FixtureTime.instant),
                    SourceSystem.GitLab to IntegrationSettings(SourceSystem.GitLab, enabled = true, instanceUrl = "https://gitlab.example.com", organisation = "grp"),
                    SourceSystem.Jira to IntegrationSettings(SourceSystem.Jira, enabled = false, instanceUrl = "https://x.atlassian.net", boardId = BoardId("12"), storyPointsField = "customfield_9"),
                ),
                metrics = MetricsSettings(sprintLengthDays = 7, countReviewsAsContribution = false, linkMergeRequestsByKey = false, countUnpointedAsOne = true, firstResponseTargetHours = 4),
                sync = SyncSettings(frequencyMinutes = 15),
                appearance = Appearance.Dark,
                translucency = TranslucencySettings(enabled = false, transparency = 100, blur = 0),
                theme = Theme.Purple,
                cloud = CloudSettings(sendMetrics = true, apiUrl = "https://api-stg.kodeline.io"),
                updates = UpdateSettings(autoInstall = true),
            )
            repository.save(settings).shouldBeRight()
            repository.load().shouldBeRight() shouldBe settings
        }
    }
})

abstract class SyncLogRepositoryContract(factory: suspend () -> SyncLogRepository) : BehaviorSpec({
    Given("sync log entries for two sources") {
        val repository = factory()
        val first = SyncLogEntry(SourceSystem.GitHub, AccessMethod.Api, FixtureTime.instant, FixtureTime.instant + 1.hours, SyncOutcome.Completed(3, 0, 0))
        val second = SyncLogEntry(SourceSystem.GitHub, AccessMethod.Cli, FixtureTime.instant + 2.hours, FixtureTime.instant + 3.hours, SyncOutcome.Failed(SyncError.SourceControl(SourceControlError.Unauthorized)))
        val jira = SyncLogEntry(SourceSystem.Jira, AccessMethod.Api, FixtureTime.instant, FixtureTime.instant + 1.hours, SyncOutcome.Completed(0, 12, 2))
        repository.record(first).shouldBeRight()
        repository.record(jira).shouldBeRight()
        repository.record(second).shouldBeRight()

        Then("latest keeps the last entry per source") {
            repository.latest().shouldBeRight() shouldBe mapOf(SourceSystem.GitHub to second, SourceSystem.Jira to jira)
        }
        Then("clear empties it") {
            repository.clear().shouldBeRight()
            repository.latest().shouldBeRight() shouldBe emptyMap()
        }
    }
})

abstract class VelocityReportRepositoryContract(factory: suspend () -> VelocityReportRepository) : BehaviorSpec({
    Given("no report yet") {
        val repository = factory()
        Then("latest is null") { repository.latest().shouldBeRight().shouldBeNull() }
        Then("a saved report is returned unchanged") {
            val report: VelocityReport = VelocityCalculator.calculate(
                listOf(sprint { id = "S1"; starts(2026, 8, 4); committed(30); delivered(28); closed() }),
            )
            repository.save(report).shouldBeRight()
            repository.latest().shouldBeRight() shouldBe report
        }
    }
})

abstract class SecretStoreContract(factory: suspend () -> SecretStore) : BehaviorSpec({
    Given("an empty secret store") {
        val store = factory()
        val key = SecretKey.token(SourceSystem.GitHub)
        Then("a missing key reads as null") { store.get(key).shouldBeRight().shouldBeNull() }
        Then("put, overwrite and delete round-trip") {
            store.put(key, "ghp_first").shouldBeRight()
            store.get(key).shouldBeRight() shouldBe "ghp_first"
            store.put(key, "ghp_second").shouldBeRight()
            store.get(key).shouldBeRight() shouldBe "ghp_second"
            store.delete(key).shouldBeRight()
            store.get(key).shouldBeRight().shouldBeNull()
        }
    }
})

abstract class PendingMetricsRepositoryContract(factory: suspend () -> PendingMetricsRepository) : BehaviorSpec({
    Given("two captures queued") {
        val repository = factory()
        val first = metricsCapture { key = "desktop-key-000000000001"; module = MetricsModule.Velocity; sprints("S24", "S23"); payload = """{"rows":[]}"""; bodyHash = "h1" }
        val second = metricsCapture { key = "desktop-key-000000000002"; module = MetricsModule.Overview; bodyHash = "h2" }
        repository.enqueue(first).shouldBeRight()
        repository.enqueue(second).shouldBeRight()

        Then("they come back in the order they were queued, whole") {
            repository.pending().shouldBeRight() shouldBe listOf(first, second)
        }
        Then("queueing a key again leaves the queue as it was") {
            repository.enqueue(first.copy(bodyHash = "other")).shouldBeRight()
            repository.pending().shouldBeRight() shouldBe listOf(first, second)
        }
        Then("a sent capture leaves the queue and its body is remembered for its module and selection") {
            repository.markPushed(first, FixtureTime.instant).shouldBeRight()
            repository.remove(first.idempotencyKey).shouldBeRight()
            repository.pending().shouldBeRight() shouldBe listOf(second)
            repository.lastPushedHash(MetricsModule.Velocity, "S23,S24").shouldBeRight() shouldBe "h1"
            repository.lastPushedHash(MetricsModule.Velocity, "S24").shouldBeRight().shouldBeNull()
            repository.lastPushedAt().shouldBeRight() shouldBe FixtureTime.instant
        }
        Then("clear empties the queue and forgets what was sent") {
            repository.markPushed(second, FixtureTime.instant + 1.hours).shouldBeRight()
            repository.clear().shouldBeRight()
            repository.pending().shouldBeRight().shouldBeEmpty()
            repository.lastPushedHash(MetricsModule.Overview, "S24").shouldBeRight().shouldBeNull()
            repository.lastPushedAt().shouldBeRight().shouldBeNull()
            repository.remove(IdempotencyKey("desktop-key-unknown-000")).shouldBeRight()
        }
    }
})

abstract class CloudAccountRepositoryContract(factory: suspend () -> CloudAccountRepository) : BehaviorSpec({
    Given("a fresh cloud account repository") {
        val repository = factory()
        Then("there is no account until one is saved, and clear forgets it") {
            repository.load().shouldBeRight().shouldBeNull()
            repository.save(cloudAccount()).shouldBeRight()
            repository.save(cloudAccount { email = "ana@example.com" }).shouldBeRight()
            repository.load().shouldBeRight() shouldBe cloudAccount { email = "ana@example.com" }
            repository.clear().shouldBeRight()
            repository.load().shouldBeRight().shouldBeNull()
        }
    }
})

abstract class PendingUpdateRepositoryContract(factory: suspend () -> PendingUpdateRepository) : BehaviorSpec({
    Given("a fresh pending update repository") {
        val repository = factory()
        Then("nothing is pending until a version is saved; the newest save wins and clear forgets it") {
            repository.load().shouldBeRight().shouldBeNull()
            val found = PendingUpdate(availableUpdate { version = "1.1.0"; sizeBytes = 120_000_000 })
            repository.save(found).shouldBeRight()
            repository.load().shouldBeRight() shouldBe found
            val downloaded = found.downloadedTo("/home/luis/.kodeline/updates/1.1.0/Kodeline-1.1.0.dmg")
            repository.save(downloaded).shouldBeRight()
            repository.load().shouldBeRight() shouldBe downloaded
            repository.clear().shouldBeRight()
            repository.load().shouldBeRight().shouldBeNull()
        }
    }
})

abstract class CloudMetricsRepositoryContract(factory: suspend () -> CloudMetricsRepository) : BehaviorSpec({
    Given("a capture the account holds") {
        val repository = factory()
        val velocity = CloudMetrics(RemoteSnapshotId("snapshot-1"), MetricsModule.Velocity, setOf(SprintId("S24"), SprintId("S23")), FixtureTime.instant, """{"rows":[]}""", "h1")
        repository.keep(velocity).shouldBeRight()

        Then("it comes back whole for its module and selection, and for no other") {
            repository.held(MetricsModule.Velocity, "S23,S24").shouldBeRight() shouldBe velocity
            repository.held(MetricsModule.Velocity, "S24").shouldBeRight().shouldBeNull()
            repository.held(MetricsModule.Overview, "S23,S24").shouldBeRight().shouldBeNull()
            repository.heldIds().shouldBeRight() shouldBe setOf(velocity.id)
        }
        Then("a later capture of the same selection replaces it, an earlier one does not") {
            val later = velocity.copy(id = RemoteSnapshotId("snapshot-2"), capturedAt = FixtureTime.instant + 1.hours, bodyHash = "h2")
            repository.keep(later).shouldBeRight()
            repository.keep(velocity.copy(id = RemoteSnapshotId("snapshot-0"), capturedAt = FixtureTime.instant - 1.hours)).shouldBeRight()
            repository.held(MetricsModule.Velocity, "S23,S24").shouldBeRight() shouldBe later
            repository.heldIds().shouldBeRight() shouldBe setOf(later.id)
        }
        Then("clear forgets everything") {
            repository.clear().shouldBeRight()
            repository.heldIds().shouldBeRight().shouldBeEmpty()
        }
    }
})
