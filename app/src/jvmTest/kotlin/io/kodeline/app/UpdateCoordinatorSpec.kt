package io.kodeline.app

import io.kodeline.application.AppClock
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.usecase.CheckForUpdate
import io.kodeline.application.usecase.InstallPendingUpdate
import io.kodeline.application.usecase.RegisterUpdateAgent
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.availableUpdate
import io.kodeline.domain.error.UpdateError
import io.kodeline.domain.model.DesktopPlatform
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
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.io.path.Path
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateCoordinatorSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    val scope = TestScope()
    val releases = FakeReleases(mapOf(DesktopPlatform.MacOs to availableUpdate { version = "1.1.0" }))
    val pending = InMemoryPendingUpdateRepository()
    val settings = InMemorySettingsRepository(Settings.Default.copy(updates = UpdateSettings(autoInstall = true)))
    val bus = RecordingDomainEventBus()
    val clock = AppClock({ FixtureTime.instant })
    val cloud = FakeCloud()
    val keeper = CloudSessionKeeper(cloud, InMemoryCloudAccountRepository(), InMemorySecretStore(), clock)
    val installer = FakeUpdateInstaller()
    val agent = FakeUpdateAgent()
    val sync = Mutex()
    var quits = 0
    fun coordinator(executable: String? = "/Applications/Kodeline.app/Contents/MacOS/Kodeline") = UpdateCoordinator(
        AppInstallation(appVersion("1.0.0"), DesktopPlatform.MacOs, executable, Path("/tmp/kodeline-updates-spec"), Path("/tmp/update.log")),
        CheckForUpdate(releases, pending, settings, keeper, bus, clock),
        InstallPendingUpdate(installer, pending, bus, clock),
        RegisterUpdateAgent(agent),
        pending, settings,
        exclusive = { block -> sync.withLock { block() } },
        scope, quit = { quits++ },
    )

    Given("an installed app with auto-update on and an approved account, while a sync runs") {
        keeper.begin(cloud.login("luis@example.com", "x").getOrNull()!!)
        sync.tryLock()
        val updates = coordinator()
        updates.start()
        scope.runCurrent()

        Then("it registers the agent, downloads the new version and waits for the sync before installing") {
            agent.registered shouldBe listOf("/Applications/Kodeline.app/Contents/MacOS/Kodeline")
            updates.available.value?.ready shouldBe true
            installer.installed.shouldBeEmpty()
            quits shouldBe 0

            sync.unlock()
            scope.runCurrent()
            installer.installed shouldBe listOf("/tmp/kodeline-updates-spec/1.1.0/Kodeline-1.1.0.dmg")
            quits shouldBe 1
        }
    }

    Given("an install that fails") {
        keeper.begin(cloud.login("luis@example.com", "x").getOrNull()!!)
        installer.error = UpdateError.InstallFailed("hdiutil exited with 1")
        coordinator().start()
        scope.runCurrent()
        scope.advanceTimeBy(5.minutes)

        Then("it is not tried again in this run and the app stays open") {
            quits shouldBe 0
            bus.of<io.kodeline.domain.event.DomainEvent.UpdateEvent.UpdateFailed>().size shouldBe 1
        }
    }

    Given("auto-update off") {
        settings.save(Settings.Default).getOrNull()
        val updates = coordinator()
        updates.start()
        scope.runCurrent()

        Then("the version is only offered, with nothing downloaded or installed") {
            updates.available.value?.version shouldBe appVersion("1.1.0")
            releases.downloads.shouldBeEmpty()
            installer.installed.shouldBeEmpty()
        }
    }

    Given("a run from the sources") {
        coordinator(executable = null).start()
        scope.runCurrent()

        Then("nothing happens at all") {
            agent.registered.shouldBeEmpty()
            pending.load().getOrNull() shouldBe null
        }
    }

    afterTest { scope.cancel() }
})
