package io.kodeline.ui.presentation.screens.settings

import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
import kotlinx.datetime.TimeZone


// The switch "Sincronizar métricas com a conta": blocked, and shown off, without a session.
data class SharingSwitch(val enabled: Boolean, val checked: Boolean)

fun sharingSwitch(status: CloudStatus?): SharingSwitch = SharingSwitch(enabled = status?.signedIn == true, checked = status?.sharing == true)

// The server's answer in the user's words; the codes are the ones the server documents.
fun cloudErrorText(error: DomainError, apiUrl: String): String {
    if (error !is CloudError) return error.message
    return when (error) {
        is CloudError.Rejected -> when (error.code) {
            "INVALID_CREDENTIALS" -> Strings.cloudInvalidCredentials
            "EMAIL_ALREADY_REGISTERED" -> Strings.cloudEmailTaken
            "WEAK_PASSWORD" -> Strings.cloudWeakPassword
            "INVALID_EMAIL" -> Strings.cloudInvalidEmail
            "INVALID_DISPLAY_NAME" -> Strings.cloudInvalidName
            else -> error.message
        }
        is CloudError.RateLimited -> Strings.cloudTooManyAttempts.replace("%s", Format.duration(error.retryAfter))
        is CloudError.Offline -> Strings.cloudOffline.replace("%s", apiUrl)
        is CloudError.ServerNotAllowed -> Strings.cloudServerNotAllowed
        CloudError.NotSignedIn -> Strings.cloudSendNeedsSession
        CloudError.Unauthenticated, CloudError.SessionExpired, is CloudError.Retryable -> error.message
    }
}
