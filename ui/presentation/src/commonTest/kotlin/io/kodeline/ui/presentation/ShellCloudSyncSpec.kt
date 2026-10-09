package io.kodeline.ui.presentation

import io.kodeline.application.AppClock
import io.kodeline.application.SprintResolver
import io.kodeline.application.cloud.CloudServer
import io.kodeline.application.cloud.CloudSessionKeeper
import io.kodeline.application.readmodel.SyncReport
import io.kodeline.application.usecase.GetCloudStatus
import io.kodeline.application.usecase.ListSprints
import io.kodeline.application.usecase.LoadSettings
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.appVersion
import io.kodeline.domain.dsl.cloudAccount
import io.kodeline.domain.model.CloudSettings
import io.kodeline.domain.model.Settings
import io.kodeline.domain.port.memory.InMemoryCloudAccountRepository
import io.kodeline.domain.port.memory.InMemoryPendingMetricsRepository
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.testing.FakeCloud
import io.kodeline.testing.RecordingDomainEventBus
import io.kodeline.domain.model.PendingUpdate
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.TimeZone
import io.kodeline.ui.presentation.SyncTrigger
import io.kodeline.ui.presentation.UpdateStatus
import io.kodeline.ui.presentation.CloudSyncConfirmation
import io.kodeline.ui.presentation.ShellViewModel

private class CountingSyncTrigger : SyncTrigger {
    var cycles = 0
    override val running: StateFlow<Boolean> = MutableStateFlow(false)
    override val nextSyncAt: StateFlow<Instant?> = MutableStateFlow(null)
    override suspend fun syncNow(): SyncReport? {
        cycles++
        return SyncReport(emptyMap())
    }
}

object NoUpdates : UpdateStatus {
    override val current = appVersion("1.0.0")
    override val available: StateFlow<PendingUpdate?> = MutableStateFlow(null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ShellCloudSyncSpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    fun shell(settings: Settings, signedIn: Boolean): Pair<ShellViewModel, CountingSyncTrigger> {
        val clock = AppClock({ FixtureTime.instant }, TimeZone.UTC)
        val repository = InMemorySettingsRepository(settings)
        val accounts = InMemoryCloudAccountRepository(if (signedIn) cloudAccount { email = "luis@example.com" } else null)
        val keeper = CloudSessionKeeper(FakeCloud(), accounts, InMemorySecretStore(), clock)
        val trigger = CountingSyncTrigger()
        val scope = CoroutineScope(UnconfinedTestDispatcher())
        afterTest { scope.cancel() }
        val shell = ShellViewModel(
            ListSprints(SprintResolver(InMemorySprintRepository(), repository, clock)), LoadSettings(repository), trigger, RecordingDomainEventBus(), scope,
            GetCloudStatus(keeper, InMemoryPendingMetricsRepository(), CloudServer(fixed = null, repository), repository),
            NoUpdates,
        )
        return shell to trigger
    }

    val sending = Settings.Default.withCloud(CloudSettings(sendMetrics = true, apiUrl = "https://api-stg.kodeline.io"))

    Given("sending is off") {
        val (shell, trigger) = shell(Settings.Default, signedIn = true)
        When("the developer clicks Sincronizar agora") {
            shell.syncNow()
            Then("it syncs at once, without asking") {
                trigger.cycles shouldBe 1
                shell.cloudConfirmation.value.shouldBeNull()
            }
        }
    }

    Given("sending is on but nobody is signed in") {
        val (shell, trigger) = shell(sending, signedIn = false)
        When("the developer clicks Sincronizar agora") {
            shell.syncNow()
            Then("nothing will be sent, so it syncs at once") { trigger.cycles shouldBe 1 }
        }
    }

    Given("sending is on with a signed-in account") {
        val (shell, trigger) = shell(sending, signedIn = true)
        When("the developer clicks Sincronizar agora") {
            shell.syncNow()
            Then("the dialog opens with the server and the account, and nothing syncs yet") {
                shell.cloudConfirmation.value shouldBe CloudSyncConfirmation("https://api-stg.kodeline.io", "luis@example.com")
                trigger.cycles shouldBe 0
            }
            And("confirms") {
                shell.confirmCloudSync()
                Then("the sync runs and the dialog closes") {
                    trigger.cycles shouldBe 1
                    shell.cloudConfirmation.value.shouldBeNull()
                }
            }
            And("cancels") {
                shell.dismissCloudSync()
                Then("nothing syncs") {
                    trigger.cycles shouldBe 0
                    shell.cloudConfirmation.value.shouldBeNull()
                }
            }
        }
    }
})
