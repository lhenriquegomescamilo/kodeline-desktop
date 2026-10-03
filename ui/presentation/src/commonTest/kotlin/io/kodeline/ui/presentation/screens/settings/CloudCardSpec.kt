package io.kodeline.ui.presentation.screens.settings

import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.domain.dsl.cloudAccount
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.model.CloudSettings
import io.kodeline.ui.presentation.Strings
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import io.kodeline.ui.presentation.screens.settings.SharingSwitch
import io.kodeline.ui.presentation.screens.settings.sharingSwitch
import io.kodeline.ui.presentation.screens.settings.cloudErrorText

class CloudCardSpec : BehaviorSpec({
    fun status(signedIn: Boolean, sending: Boolean) = CloudStatus(if (signedIn) cloudAccount() else null, CloudSettings(sendMetrics = sending), pending = 0, lastPushedAt = null)

    Given("the switch Sincronizar métricas com a conta") {
        Then("without a session it is blocked and shown off, whatever was saved") {
            sharingSwitch(null) shouldBe SharingSwitch(enabled = false, checked = false)
            sharingSwitch(status(signedIn = false, sending = true)) shouldBe SharingSwitch(enabled = false, checked = false)
        }
        Then("with a session it can be turned on and off") {
            sharingSwitch(status(signedIn = true, sending = false)) shouldBe SharingSwitch(enabled = true, checked = false)
            sharingSwitch(status(signedIn = true, sending = true)) shouldBe SharingSwitch(enabled = true, checked = true)
        }
    }

    Given("the server's refusals") {
        Then("the known ones read in the user's words") {
            cloudErrorText(CloudError.Rejected("INVALID_CREDENTIALS", "e-mail or password is incorrect"), "https://x") shouldBe Strings.cloudInvalidCredentials
            cloudErrorText(CloudError.Rejected("EMAIL_ALREADY_REGISTERED", "taken"), "https://x") shouldBe Strings.cloudEmailTaken
            cloudErrorText(CloudError.Offline("refused"), "https://x") shouldBe Strings.cloudOffline.replace("%s", "https://x")
            cloudErrorText(CloudError.RateLimited(15.minutes), "https://x") shouldBe Strings.cloudTooManyAttempts.replace("%s", io.kodeline.ui.presentation.Format.duration(15.minutes))
        }
    }
})
