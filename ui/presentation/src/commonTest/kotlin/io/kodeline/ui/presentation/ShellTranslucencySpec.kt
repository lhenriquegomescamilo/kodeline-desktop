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
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.TranslucencySettings
import io.kodeline.domain.port.memory.InMemoryCloudAccountRepository
import io.kodeline.domain.port.memory.InMemoryPendingMetricsRepository
import io.kodeline.domain.port.memory.InMemorySecretStore
import io.kodeline.domain.port.memory.InMemorySettingsRepository
import io.kodeline.domain.port.memory.InMemorySprintRepository
import io.kodeline.testing.FakeCloud
import io.kodeline.testing.RecordingDomainEventBus
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.datetime.TimeZone

private object IdleSyncTrigger : SyncTrigger {
    override val running: StateFlow<Boolean> = MutableStateFlow(false)
    override val nextSyncAt: StateFlow<Instant?> = MutableStateFlow(null)
    override suspend fun syncNow(): SyncReport? = null
}

// The window's glass follows the saved settings, and the Settings form while it is edited.
@OptIn(ExperimentalCoroutinesApi::class)
class ShellTranslucencySpec : BehaviorSpec({
    isolationMode = IsolationMode.InstancePerLeaf

    val saved = TranslucencySettings(enabled = true, transparency = 30, blur = 70)
    val repository = InMemorySettingsRepository(Settings.Default.withTranslucency(saved))
    val clock = AppClock({ FixtureTime.instant }, TimeZone.UTC)
    val scope = CoroutineScope(UnconfinedTestDispatcher())
    afterTest { scope.cancel() }
    val shell = ShellViewModel(
        ListSprints(SprintResolver(InMemorySprintRepository(), repository, clock)), LoadSettings(repository), IdleSyncTrigger, RecordingDomainEventBus(), scope,
        GetCloudStatus(CloudSessionKeeper(FakeCloud(), InMemoryCloudAccountRepository(null), InMemorySecretStore(), clock), InMemoryPendingMetricsRepository(), CloudServer(fixed = null, repository), repository),
        NoUpdates,
    )

    Given("the saved glass") {
        shell.refreshSettings()
        val edited = saved.copy(transparency = 90, blur = 10)
        Then("the window shows it") { shell.translucency.value shouldBe saved }

        When("Settings previews other levels") {
            shell.previewTranslucency(edited)
            Then("the window shows them at once") { shell.translucency.value shouldBe edited }
        }
        When("the settings are read again during a preview") {
            shell.previewTranslucency(edited)
            shell.refreshSettings()
            Then("the preview stays") { shell.translucency.value shouldBe edited }
        }
        When("Settings closes without saving") {
            shell.previewTranslucency(edited)
            shell.previewTranslucency(null)
            Then("the window goes back to the saved glass") { shell.translucency.value shouldBe saved }
        }
    }
})
