package io.kodeline.ui.presentation

import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncCompleted
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncFailed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncProgressed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncStarted
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncStage
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.kodeline.ui.presentation.StepTone
import io.kodeline.ui.presentation.SyncActivity

class SyncActivitySpec : BehaviorSpec({
    val t0 = FixtureTime.instant

    Given("a cycle that starts, narrates GitHub and fails GitLab") {
        val activity = SyncActivity.started(t0)
            .on(SyncStarted(SourceSystem.GitHub, AccessMethod.Cli, t0 + 1.seconds))
            .on(SyncProgressed(SourceSystem.GitHub, SyncStage.MergeRequests, 12, t0 + 5.seconds))
            .on(SyncCompleted(SourceSystem.GitHub, 12, 0, 0, t0 + 20.seconds))
            .on(SyncStarted(SourceSystem.GitLab, AccessMethod.Api, t0 + 21.seconds))
            .on(SyncFailed(SourceSystem.GitLab, SyncError.SourceControl(SourceControlError.Unauthorized), t0 + 30.seconds))

        Then("it is running, the steps read in order and progress counts finished sources") {
            activity.isRunning shouldBe true
            activity.steps.map { it.text } shouldBe listOf(
                "GitHub: a obter dados (CLI)", "GitHub: 12 merge requests / pull requests", "GitHub: concluído",
                "GitLab: a obter dados (API)", "GitLab: falhou — ${SourceControlError.Unauthorized.message}",
            )
            activity.steps.last().tone shouldBe StepTone.Error
            activity.progress(3) shouldBe (2f / 3)
            activity.elapsed(t0 + 45.seconds) shouldBe 45.seconds
        }
        Then("finishing freezes the elapsed time") {
            val done = activity.finished(t0 + 1.minutes)
            done.isRunning shouldBe false
            done.elapsed(t0 + 5.minutes) shouldBe 1.minutes
        }
    }

    Given("no cycle yet") {
        Then("nothing is running, no progress and no elapsed time") {
            SyncActivity.Idle.isRunning shouldBe false
            SyncActivity.Idle.progress(2).shouldBeNull()
            SyncActivity.Idle.elapsed(t0).shouldBeNull()
            SyncActivity.Idle.finished(t0) shouldBe SyncActivity.Idle
        }
    }

    Given("more steps than the panel shows") {
        var activity = SyncActivity.started(t0)
        repeat(SyncActivity.MAX_STEPS + 3) { activity = activity.on(SyncProgressed(SourceSystem.Jira, SyncStage.Tickets, it, t0)) }
        Then("only the most recent ones are kept") { activity.steps shouldHaveSize SyncActivity.MAX_STEPS }
    }
})
