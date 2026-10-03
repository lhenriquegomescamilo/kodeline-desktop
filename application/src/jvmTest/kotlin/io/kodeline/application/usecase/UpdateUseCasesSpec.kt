package io.kodeline.application.usecase

import io.kodeline.application.AppClock
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.readmodel.UpdateCheck
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.DesktopPlatform
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.UpdateSettings
import io.kodeline.domain.port.memory.InMemoryCloudAccountRepository
import io.kodeline.domain.port.memory.InMemoryPendingUpdateRepository
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.testing.FakeCloud
import io.kodeline.testing.FakeReleases
import io.kodeline.testing.FakeUpdateAgent
import io.kodeline.testing.FakeUpdateInstaller
import io.kodeline.testing.RecordingDomainEventBus
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class UpdateUseCasesSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    val clock = AppClock({ FixtureTime.instant })
    val newer = availableUpdate { version = "1.1.0"; fileName = "Kodeline-1.1.0.dmg" }
    val releases = FakeReleases(mapOf(DesktopPlatform.MacOs to newer))
    val pending = InMemoryPendingUpdateRepository()
    val settings = InMemorySettingsRepository()
    val cloud = FakeCloud()
    val keeper = CloudSessionKeeper(cloud, InMemoryCloudAccountRepository(), InMemorySecretStore(), clock)
    val bus = RecordingDomainEventBus()
    val check = CheckForUpdate(releases, pending, settings, keeper, bus, clock)
    fun on(version: String) = CheckForUpdate.Command(appVersion(version), DesktopPlatform.MacOs, "/home/luis/.kodeline/updates")
    suspend fun signIn() = keeper.begin(cloud.login("luis@example.com", "x").shouldBeRight()).shouldBeRight()

    Given("auto-update off and a newer version on the server") {
        signIn()
        When("the app checks twice") {
            val first = check(on("1.0.0")).shouldBeRight()
            val second = check(on("1.0.0")).shouldBeRight()

            Then("the version is kept as pending, without asking for a link or downloading") {
                pending.load().shouldBeRight() shouldBe PendingUpdate(newer)
                releases.links.shouldBeEmpty()
                releases.downloads.shouldBeEmpty()
            }
            Then("it is announced once") {
                first.shouldBeInstanceOf<UpdateCheck.Available>().first shouldBe true
                second.shouldBeInstanceOf<UpdateCheck.Available>().first shouldBe false
                bus.of<DomainEvent.UpdateEvent.UpdateAvailable>().single().version shouldBe appVersion("1.1.0")
            }
        }
    }

    Given("auto-update on") {
        settings.save(Settings.Default.copy(updates = UpdateSettings(autoInstall = true))).shouldBeRight()

        When("signed in to an approved account") {
            signIn()
            val found = check(on("1.0.0")).shouldBeRight().shouldBeInstanceOf<UpdateCheck.Available>()

            Then("the installer comes through a signed link with the session into its version's folder") {
                releases.links shouldHaveSize 1
                releases.downloads.single().second shouldBe "/home/luis/.kodeline/updates/1.1.0"
                found.pending.installer shouldBe "/home/luis/.kodeline/updates/1.1.0/Kodeline-1.1.0.dmg"
            }
            Then("a later check does not download it again") {
                check(on("1.0.0")).shouldBeRight()
                releases.downloads shouldHaveSize 1
            }
        }

        When("nobody is signed in") {
            val found = check(on("1.0.0")).shouldBeRight().shouldBeInstanceOf<UpdateCheck.Available>()

            Then("the version is only announced: no link, no download, no failure") {
                found.pending.ready shouldBe false
                releases.links.shouldBeEmpty()
                bus.of<DomainEvent.UpdateEvent.UpdateFailed>().shouldBeEmpty()
            }
        }

        When("the account's beta request is not approved") {
            signIn()
            releases.approved = false
            val found = check(on("1.0.0")).shouldBeRight().shouldBeInstanceOf<UpdateCheck.Available>()

            Then("the server refuses the link and the version stays announced, not failed") {
                releases.links shouldHaveSize 1
                found.pending.ready shouldBe false
                releases.downloads.shouldBeEmpty()
                bus.of<DomainEvent.UpdateEvent.UpdateFailed>().shouldBeEmpty()
            }
        }

        When("the download fails verification") {
            signIn()
            releases.downloadError = UpdateError.IntegrityFailed("1.1.0", "signature")
            val error = check(on("1.0.0")).shouldBeLeft()

            Then("the version stays announced but not ready, and the failure is published") {
                error.shouldBeInstanceOf<UpdateError.IntegrityFailed>()
                pending.load().shouldBeRight()?.ready shouldBe false
                bus.of<DomainEvent.UpdateEvent.UpdateFailed>() shouldHaveSize 1
            }
        }
    }

    Given("this app is already on the newest version") {
        pending.save(PendingUpdate(newer)).shouldBeRight()

        Then("nothing is pending any more and nothing is announced") {
            check(on("1.1.0")).shouldBeRight() shouldBe UpdateCheck.UpToDate
            pending.load().shouldBeRight().shouldBeNull()
            bus.published.shouldBeEmpty()
        }
        Then("nothing published for the platform counts the same") {
            releases.published = emptyMap()
            check(on("1.0.0")).shouldBeRight() shouldBe UpdateCheck.UpToDate
        }
    }

    Given("a verified installer") {
        val installer = FakeUpdateInstaller()
        val install = InstallPendingUpdate(installer, pending, bus, clock)
        pending.save(PendingUpdate(newer).downloadedTo("/u/1.1.0/Kodeline-1.1.0.dmg")).shouldBeRight()

        Then("it goes to the system and the app is told it is installing") {
            install().shouldBeRight() shouldBe appVersion("1.1.0")
            installer.installed shouldBe listOf("/u/1.1.0/Kodeline-1.1.0.dmg")
            bus.of<DomainEvent.UpdateEvent.UpdateInstalling>().single().version shouldBe appVersion("1.1.0")
        }
        Then("a failure is published and nothing claims to be installing") {
            installer.error = UpdateError.InstallFailed("hdiutil exited with 1")
            install().shouldBeLeft()
            bus.of<DomainEvent.UpdateEvent.UpdateFailed>() shouldHaveSize 1
            bus.of<DomainEvent.UpdateEvent.UpdateInstalling>().shouldBeEmpty()
        }
    }

    Given("nothing downloaded") {
        Then("there is nothing to install") {
            InstallPendingUpdate(FakeUpdateInstaller(), pending, bus, clock)().shouldBeLeft().shouldBeInstanceOf<UpdateError.NotSupported>()
        }
    }

    Given("the update agent") {
        Then("is registered with the app's executable") {
            val agent = FakeUpdateAgent()
            RegisterUpdateAgent(agent)("/Applications/Kodeline.app/Contents/MacOS/Kodeline").shouldBeRight()
            agent.registered shouldBe listOf("/Applications/Kodeline.app/Contents/MacOS/Kodeline")
        }
    }
})
