package io.kodeline.application.usecase

import io.kodeline.application.SprintResolver
import io.kodeline.application.readmodel.ActivityKind
import io.kodeline.application.readmodel.ContributionStateFilter
import io.kodeline.application.readmodel.byRepository
import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.domain.model.Language
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SyncSettings
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class QueriesSpec : BehaviorSpec({
    suspend fun populated(): TestGraph {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub, SourceSystem.Jira)
        graph.sprints.upsertAll(
            listOf(
                sprint { id = "S23"; name = "Sprint 23"; starts(2026, 8, 18); committed(32); delivered(30); closed() },
                sprint { id = "S24"; name = "Sprint 24"; starts(2026, 9, 1); committed(36); active() },
            ),
        ).shouldBeRight()
        graph.contributions.upsertAll(
            listOf(
                commit { sha = "1111111"; author = "me"; on(2026, 8, 20) },
                commit { sha = "2222222"; author = "me"; on(2026, 9, 2) },
                commit { sha = "3333333"; author = "me"; on(2026, 9, 3) },
                mergeRequest { number = 1; author = "me"; title = "PAY-1 first"; opened(2026, 9, 1); merged(after = 1.days); lines(100, 20); files = 3; comments = 2; repository(SourceSystem.GitHub, "kodeline", "web"); linked("PT-1") },
                mergeRequest { number = 2; author = "me"; title = "second"; opened(2026, 9, 2); merged(after = 3.days); lines(10, 5) },
                mergeRequest { number = 3; author = "me"; title = "third"; opened(2026, 9, 3); merged(after = 2.days) },
                mergeRequest { number = 4; author = "me"; title = "fourth"; opened(2026, 9, 4); merged(after = 2.days) },
                mergeRequest { number = 5; author = "me"; title = "fifth"; opened(2026, 9, 5); merged(after = 2.days) },
                mergeRequest { number = 6; author = "me"; title = "sixth"; opened(2026, 9, 6); merged(after = 2.days) },
                mergeRequest { number = 7; author = "me"; title = "open one"; opened(2026, 9, 7); open() },
                mergeRequest { number = 8; author = "alice"; title = "not mine"; opened(2026, 9, 7); merged() },
                review { reviewer = "me"; author = "alice"; number = 8; requested(2026, 9, 8); submitted(after = 2.hours); comments = 3 },
                review { reviewer = "bob"; author = "me"; number = 2; requested(2026, 9, 2); submitted(after = 6.hours); comments = 4 },
            ),
        ).shouldBeRight()
        graph.tickets.upsertAll(
            listOf(
                ticket { key("PT-1"); sprint("S24"); story(); points(5); created(2026, 9, 1); started(1.days); done(2.days); comment(by = "Ana", text = "Ship it"); linkedTo("PT-2", relation = "blocks", summary = "Next step") },
                ticket { key("PT-2"); sprint("S24"); task(); points(3); created(2026, 9, 2); started(1.days) },
                ticket { key("PT-3"); sprint("S24"); bug(); points(1); created(2026, 9, 3) },
                ticket { key("PT-4"); sprint("S23"); story(); points(8); created(2026, 8, 19); started(1.days); done(3.days) },
                // Reported by me and unassigned; commented by me but alice's: neither counts as mine.
                ticket { key("PT-5"); sprint("S24"); story(); points(2); created(2026, 9, 4); unassigned(); involvement(TicketRole.Reporter) },
                ticket { key("PT-6"); sprint("S24"); bug(); points(1); created(2026, 9, 5); assignee = "alice"; started(1.days); done(1.days); involvement(TicketRole.Commenter) },
            ),
        ).shouldBeRight()
        return graph
    }

    Given("contributions synced but no sprint yet (no issue tracker configured)") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitLab)
        graph.contributions.upsertAll(
            listOf(
                mergeRequest { number = 1; author = "me"; title = "recent"; opened(2026, 9, 5); merged(after = 1.days) },
                mergeRequest { number = 2; author = "me"; title = "old"; opened(2026, 8, 1); merged(after = 1.days) },
                commit { sha = "9999999"; author = "me"; on(2026, 9, 9) },
            ),
        ).shouldBeRight()

        Then("the screens fall back to the current period: sprint length from settings, ending today") {
            val options = graph.listSprints().shouldBeRight()
            options.single().name shouldBe SprintResolver.CURRENT_PERIOD_NAME
            options.single().window.start shouldBe kotlinx.datetime.LocalDate(2026, 8, 28)
            options.single().window.end shouldBe kotlinx.datetime.LocalDate(2026, 9, 10)
            graph.listContributions().shouldBeRight().groups.single().rows.single().title shouldBe "recent"
            graph.overview().shouldBeRight().scorecard.shouldNotBeNull().commits shouldBe 1
            graph.listTickets().shouldBeRight().rows.shouldBeEmpty()
        }
    }

    Given("a populated graph") {
        val graph = populated()

        When("the overview is requested") {
            val overview = graph.overview().shouldBeRight()
            Then("it shows the active sprint scorecard, velocity, recent activity and configuration state") {
                overview.sprints.map { it.id } shouldBe listOf(SprintId("S24"))
                val card = overview.scorecard.shouldNotBeNull()
                card.commits shouldBe 2
                card.mergeRequestsMerged shouldBe 6
                card.reviewsGiven shouldBe 1
                card.ticketsDone shouldBe 1
                card.pointsDelivered.value shouldBe 5
                card.deltaCommitsVsPreviousSprint.shouldNotBeNull() shouldBe (100.0 plusOrMinus 1e-9)
                overview.velocity.series.single().delivered.value shouldBe 8
                overview.recentActivity shouldHaveSize 5
                overview.recentActivity.first().kind shouldBe ActivityKind.Review
                overview.recentActivity.first().url shouldBe "https://gitlab.com/kodeline/payments/-/merge_requests/8"
                overview.recentActivity.all { it.url != null } shouldBe true
                overview.configured shouldBe true
            }
            Then("sprints link to their Jira report and the commits behind each repository are listed with links") {
                overview.sprints.single().url shouldBe "https://jira.example.com/jira/software/c/projects/kodeline/boards/12/reports/sprint-retrospective?sprint=S24"
                val commits = overview.commitsByRepository.values.single()
                commits.map { it.sha } shouldBe listOf("3333333", "2222222")
                commits.first().url shouldBe "https://gitlab.com/kodeline/payments/-/commit/3333333"
            }
        }

        When("contributions are listed for merged merge requests") {
            val view = graph.listContributions(ListContributions.Query(state = ContributionStateFilter.Merged)).shouldBeRight()
            Then("only mine in the sprint window, one group per repository, newest first, with links and KPIs") {
                view.total shouldBe 6
                view.groups.map { it.repository to it.rows.size } shouldBe listOf("kodeline/payments" to 5, "kodeline/web" to 1)
                view.groups.first().rows.first().reference shouldBe "!6"
                view.groups.first().rows.first().url shouldBe "https://gitlab.com/kodeline/payments/-/merge_requests/6"
                view.groups.first().rows.last().linkedTicket.shouldBeNull()
                view.groups.last().rows.single().reference shouldBe "#1"
                view.groups.last().rows.single().url shouldBe "https://github.com/kodeline/web/pull/1"
                view.groups.last().rows.single().let { it.filesChanged to it.comments } shouldBe (3 to 2)
                view.kpis.merged shouldBe 6
                view.kpis.medianTimeToMerge shouldBe 2.days
                view.kpis.linesAdded shouldBe 110
                view.kpis.linesRemoved shouldBe 25
                view.kpis.reviewsGiven shouldBe 1
                view.kpis.averageFirstResponse shouldBe 2.hours
            }
            Then("the time to merge lists my merged MRs in merge order, whatever the filters") {
                val timeToMerge = graph.listContributions(ListContributions.Query(state = ContributionStateFilter.Open)).shouldBeRight().timeToMerge
                timeToMerge shouldHaveSize 6
                timeToMerge.first().reference shouldBe "#1"
                timeToMerge.first().duration shouldBe 1.days
                timeToMerge.first().url shouldBe "https://github.com/kodeline/web/pull/1"
                timeToMerge.last().reference shouldBe "!6"
            }
            Then("open, review and text filters narrow the rows") {
                suspend fun single(query: ListContributions.Query) = graph.listContributions(query).shouldBeRight().groups.single().rows.single()
                single(ListContributions.Query(state = ContributionStateFilter.Open)).title shouldBe "open one"
                single(ListContributions.Query(state = ContributionStateFilter.Reviews)).reference shouldBe "!8"
                single(ListContributions.Query(state = ContributionStateFilter.Reviews)).filesChanged.shouldBeNull()
                single(ListContributions.Query(text = "first")).reference shouldBe "#1"
                single(ListContributions.Query(sources = setOf(SourceSystem.GitHub))).repository shouldBe "kodeline/web"
            }
        }

        When("tickets are listed") {
            val view = graph.listTickets().shouldBeRight()
            Then("tiles, rows, cycle time and points by type describe the active sprint") {
                view.tiles.map { it.status to it.count } shouldBe listOf(TicketStatus.ToDo to 1, TicketStatus.InProgress to 1, TicketStatus.InReview to 0, TicketStatus.Done to 1)
                view.tiles.last().points shouldBe 5
                view.rows shouldHaveSize 3
                view.rows.map { it.points } shouldBe listOf(1, 3, 5)
                view.rows.last().url shouldBe "https://jira.example.com/browse/PT-1"
                view.rows.last().mergeRequests.single().let { it.reference to it.url } shouldBe ("#1" to "https://github.com/kodeline/web/pull/1")
                view.rows.first().mergeRequests.shouldBeEmpty()
                // Density of a ticket: its comments, linked MRs with their files, and linked tickets, each with a link.
                val done = view.rows.last()
                done.filesChanged shouldBe 3
                done.mergeRequestComments shouldBe 2
                done.comments.single().let { it.author to it.url } shouldBe ("Ana" to "https://jira.example.com/browse/PT-1?focusedCommentId=1")
                done.related.single().let { Triple(it.key.value, it.relation, it.url) } shouldBe Triple("PT-2", "blocks", "https://jira.example.com/browse/PT-2")
                view.rows.last().cycleTime.shouldNotBeNull().duration shouldBe 2.days
                view.cycleTime.ticketsDone shouldBe 1
                view.pointsByType shouldBe mapOf(TicketType.Story to 5, TicketType.Task to 3, TicketType.Bug to 1)
                view.ticketsByType shouldBe mapOf(TicketType.Story to 1, TicketType.Task to 1, TicketType.Bug to 1)
            }
            Then("my involvement lists the tickets I am assigned, reported or commented on, the metrics only the assigned ones") {
                view.byRole.getValue(TicketRole.Assignee).map { it.key.value } shouldBe listOf("PT-3", "PT-2", "PT-1")
                view.byRole.getValue(TicketRole.Reporter).map { it.key.value } shouldBe listOf("PT-5")
                view.byRole.getValue(TicketRole.Commenter).map { it.key.value } shouldBe listOf("PT-6")
                graph.overview().shouldBeRight().scorecard.shouldNotBeNull().ticketsDone shouldBe 1
            }
            Then("a past sprint can be selected") {
                graph.listTickets(setOf(SprintId("S23"))).shouldBeRight().rows.single().key.value shouldBe "PT-4"
            }
            Then("several sprints add up across every screen") {
                val both = setOf(SprintId("S23"), SprintId("S24"))
                graph.listTickets(both).shouldBeRight().rows shouldHaveSize 4
                val overview = graph.overview(both).shouldBeRight()
                overview.sprints.map { it.name } shouldBe listOf("Sprint 23", "Sprint 24")
                overview.scorecard.shouldNotBeNull().commits shouldBe 3
                overview.scorecard.shouldNotBeNull().ticketsDone shouldBe 2
                overview.scorecard.shouldNotBeNull().deltaCommitsVsPreviousSprint.shouldBeNull()
                graph.listContributions(ListContributions.Query(sprintIds = both)).shouldBeRight().total shouldBe 6
                graph.reviewMetrics(both).shouldBeRight().given shouldHaveSize 1
                val history = graph.velocityHistory(sprintIds = both).shouldBeRight()
                history.rows.map { it.sprint.name } shouldBe listOf("Sprint 23", "Sprint 24")
                history.rows.map { it.reviewsGiven to it.reviewDays } shouldBe listOf(0 to 0, 1 to 1)
            }
        }

        When("velocity history is requested and exported") {
            val history = graph.velocityHistory().shouldBeRight()
            val csv = graph.exportSprintReport().shouldBeRight()
            Then("closed sprints appear with my points, tickets and merged MRs, and the CSV mirrors the table") {
                history.rows.single().sprint.name shouldBe "Sprint 23"
                history.rows.single().committed shouldBe 8
                history.rows.single().delivered shouldBe 8
                history.rows.single().tickets shouldBe 1
                history.rows.single().ticketRows.single().points shouldBe 8
                history.rows.single().deliveredRows shouldBe history.rows.single().ticketRows
                history.rows.single().mergeRequestsMerged shouldBe 0
                history.rows.single().reviewsGiven shouldBe 0
                history.reviewCorrelation.shouldBeNull()
                csv shouldStartWith ExportSprintReport.HEADER + "\n"
                csv.lines()[1] shouldBe "Sprint 23,2026-08-18,2026-08-31,8,8,1,0,1.0"
            }
        }

        When("review metrics are requested") {
            val view = graph.reviewMetrics().shouldBeRight()
            Then("given and received rows and the configurable target are present") {
                view.metrics.given.reviewsGiven shouldBe 1
                view.metrics.received.commentsReceived shouldBe 4
                view.given.single().title shouldBe "not mine"
                view.given.single().url shouldBe "https://gitlab.com/kodeline/payments/-/merge_requests/8"
                view.given.byRepository().single().repository.name shouldBe "payments"
                view.received.single().counterpart.value shouldBe "bob"
                view.firstResponseTarget shouldBe 8.hours
            }
            Then("reviews per sprint are named after the sprints, oldest first") {
                view.reviewsPerSprint.map { it.sprint.name to it.count } shouldBe listOf("Sprint 23" to 0, "Sprint 24" to 1)
                graph.reviewMetrics(setOf(SprintId("S23"))).shouldBeRight().reviewsPerSprint.map { it.sprint.name } shouldBe listOf("Sprint 23")
            }
        }

        When("sprints are listed") {
            Then("newest first, each with its Jira link") {
                val options = graph.listSprints().shouldBeRight()
                options.map { it.name } shouldBe listOf("Sprint 24", "Sprint 23")
                options.last().url shouldBe "https://jira.example.com/jira/software/c/projects/kodeline/boards/12/reports/sprint-retrospective?sprint=S23"
            }
        }

        When("settings are saved and the integration status read") {
            graph.saveSettings(MetricsSettings(sprintLengthDays = 7), SyncSettings(frequencyMinutes = 5), Appearance.Dark, TranslucencySettings(enabled = false, transparency = 80, blur = 10), Language.English, Theme.Purple, "customfield_9", UpdateSettings(autoInstall = true)).shouldBeRight()
            val status = graph.integrationStatus().shouldBeRight()
            Then("the status reflects settings, identities and CLI detection") {
                graph.loadSettings().shouldBeRight().metrics.sprintLengthDays shouldBe 7
                status.settings.metrics.sprintLengthDays shouldBe 7
                status.settings.sync.frequencyMinutes shouldBe 5
                status.settings.appearance shouldBe Appearance.Dark
                status.settings.translucency shouldBe TranslucencySettings(enabled = false, transparency = 80, blur = 10)
                status.settings.language shouldBe Language.English
                status.settings.theme shouldBe Theme.Purple
                val saved = graph.bus.of<DomainEvent.SettingsEvent.SettingsSaved>().single()
                saved.before.metrics.sprintLengthDays shouldBe 14
                saved.after.theme shouldBe Theme.Purple
                status.settings.integration(SourceSystem.Jira).storyPointsField shouldBe "customfield_9"
                status.identities.keys shouldBe setOf(SourceSystem.GitHub, SourceSystem.GitLab, SourceSystem.Jira)
                status.cli shouldHaveSize 3
                status.storedTokens.shouldBeEmpty()
            }
        }

        When("the local cache is cleared") {
            graph.clearLocalCache().shouldBeRight()
            Then("contributions, tickets, sprints and sync log are gone but settings and identities stay") {
                graph.contributions.recent(10).shouldBeRight().shouldBeEmpty()
                graph.tickets.all().shouldBeRight().shouldBeEmpty()
                graph.sprints.all().shouldBeRight().shouldBeEmpty()
                graph.developers.me().shouldBeRight().shouldNotBeNull()
                graph.overview().shouldBeRight().scorecard.shouldNotBeNull().commits shouldBe 0
            }
        }
    }
})
