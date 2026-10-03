package io.kodeline.ui.presentation

import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncCompleted
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncFailed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncProgressed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncStarted
import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncStage
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds
import io.kodeline.ui.presentation.SyncActivity
import io.kodeline.ui.presentation.NotificationLevel
import io.kodeline.ui.presentation.NotificationKind
import io.kodeline.ui.presentation.Notifications

class NotificationsSpec : BehaviorSpec({
    val t0 = FixtureTime.instant

    Given("a new version found") {
        val update = PendingUpdate(availableUpdate { version = "1.1.0" })
        val centre = Notifications().updateAvailable(update, autoInstall = false, "https://kodeline.io/pt/download", t0)
        Then("an info card names the version and links to the download page") {
            centre.items.single().kind shouldBe NotificationKind.UpdateAvailable("1.1.0", autoInstall = false)
            centre.items.single().link shouldBe "https://kodeline.io/pt/download"
        }
        Then("installing it and failing to are cards of their own; finding it is not repeated from the event") {
            val failed = UpdateError.InstallFailed("hdiutil exited with 1")
            val after = centre
                .update(DomainEvent.UpdateEvent.UpdateAvailable(appVersion("1.1.0"), t0))
                .update(DomainEvent.UpdateEvent.UpdateFailed(appVersion("1.1.0"), failed, t0))
                .update(DomainEvent.UpdateEvent.UpdateInstalling(appVersion("1.1.0"), t0))
            after.items.map { it.kind } shouldBe listOf(
                NotificationKind.UpdateInstalling("1.1.0"),
                NotificationKind.UpdateFailed("1.1.0", failed.message),
                NotificationKind.UpdateAvailable("1.1.0", autoInstall = false),
            )
        }
    }

    Given("settings saved with two changes") {
        val centre = Notifications().settingsSaved(listOf("a: 1 → 2", "b: x → y"), t0)
        Then("an unread info card carries the changes") {
            val kind = centre.items.single().kind.shouldBeInstanceOf<NotificationKind.SettingsSaved>()
            kind.level shouldBe NotificationLevel.Info
            kind.changes.size shouldBe 2
            centre.unread shouldBe 1
        }
    }

    Given("a cycle where GitHub completes and Jira fails") {
        val failure = SyncFailed(SourceSystem.Jira, SyncError.IssueTracker(IssueTrackerError.Unauthorized), t0 + 30.seconds)
        val activity = SyncActivity.started(t0)
            .on(SyncStarted(SourceSystem.GitHub, AccessMethod.Cli, t0 + 1.seconds))
            .on(SyncProgressed(SourceSystem.GitHub, SyncStage.Commits, 4, t0 + 5.seconds))
            .on(SyncCompleted(SourceSystem.GitHub, 4, 0, 0, t0 + 20.seconds))
            .on(SyncStarted(SourceSystem.Jira, AccessMethod.Api, t0 + 21.seconds))
            .on(failure)
        val centre = Notifications().syncFailed(failure, activity).cycleFinished(activity.finished(t0 + 31.seconds), t0 + 31.seconds)

        Then("an error card carries only Jira's steps and an info card the whole cycle, newest first, both unread") {
            centre.items.map { it.kind.level } shouldBe listOf(NotificationLevel.Info, NotificationLevel.Error)
            centre.items[0].kind shouldBe NotificationKind.SyncCompleted
            centre.items[0].log.size shouldBe 5
            val error = centre.items[1].kind.shouldBeInstanceOf<NotificationKind.SyncFailed>()
            error.source shouldBe SourceSystem.Jira
            error.message shouldBe IssueTrackerError.Unauthorized.message
            centre.items[1].log.map { it.source } shouldBe listOf(SourceSystem.Jira, SourceSystem.Jira)
            centre.unread shouldBe 2
        }
        Then("opening the centre marks everything read and clearing empties it") {
            centre.markAllRead().unread shouldBe 0
            centre.clear().items.shouldBeEmpty()
        }
    }

    Given("a cycle where every source failed, or no cycle at all") {
        val failed = SyncActivity.started(t0).on(SyncFailed(SourceSystem.GitLab, SyncError.IssueTracker(IssueTrackerError.Unauthorized), t0 + 1.seconds))
        Then("no completion card is added") {
            Notifications().cycleFinished(failed.finished(t0 + 2.seconds), t0 + 2.seconds).items.shouldBeEmpty()
            Notifications().cycleFinished(SyncActivity.Idle, t0).items.shouldBeEmpty()
        }
    }

    Given("a failed user action") {
        Then("it is an error card with the action and the message, kept to the last fifty") {
            var centre = Notifications()
            repeat(Notifications.MAX + 5) { centre = centre.actionFailed(SourceSystem.Jira, "Procurar boards", "HTTP 401", t0) }
            centre.items.size shouldBe Notifications.MAX
            centre.items.first().kind shouldBe NotificationKind.ActionFailed(SourceSystem.Jira, "Procurar boards", "HTTP 401")
        }
    }

    Given("what the Kodeline server did with the metrics") {
        Then("sent, deferred, refused and an expired session each leave a card; signing in does not") {
            val centre = Notifications()
                .cloud(DomainEvent.CloudEvent.SignedIn("luis@example.com", t0))
                .cloud(DomainEvent.CloudEvent.MetricsPublished(5, t0))
                .cloud(DomainEvent.CloudEvent.MetricsDeferred(5, offline = true, t0))
                .cloud(DomainEvent.CloudEvent.MetricsRejected(MetricsModule.Tickets, "rows[0].key: bad", t0))
                .cloud(DomainEvent.CloudEvent.SessionExpired(t0))
            centre.items.map { it.kind } shouldBe listOf(
                NotificationKind.CloudSessionExpired,
                NotificationKind.CloudRejected(MetricsModule.Tickets, "rows[0].key: bad"),
                NotificationKind.CloudDeferred(5, offline = true),
                NotificationKind.CloudPublished(5),
            )
        }
    }
})
