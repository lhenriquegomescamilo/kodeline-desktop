package io.kodeline.ui.desktop.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.kodeline.application.readmodel.CloudStatus
import io.kodeline.domain.error.CloudError
import io.kodeline.domain.error.DomainError
import io.kodeline.ui.desktop.Format
import io.kodeline.ui.desktop.ShellViewModel
import io.kodeline.ui.desktop.Strings
import io.kodeline.ui.desktop.components.ChipTone
import io.kodeline.ui.desktop.components.KodelineCard
import io.kodeline.ui.desktop.components.LoadingButton
import io.kodeline.ui.desktop.components.StatusChip
import io.kodeline.ui.desktop.components.VerticalGap
import io.kodeline.ui.desktop.components.actionCursor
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

@Composable
fun CloudCard(vm: SettingsViewModel, shell: ShellViewModel, modifier: Modifier = Modifier) {
    val status by shell.cloud.collectAsState()
    val form by vm.cloudForm.collectAsState()
    val busy by vm.cloudBusy.collectAsState()
    val switch = sharingSwitch(status)
    KodelineCard(
        modifier,
        title = Strings.cloudSection,
        help = Strings.helpCloudCard,
        actions = {
            if (status?.signedIn == true) StatusChip(Strings.connected, ChipTone.Success, Icons.Outlined.CheckCircle)
            else StatusChip(Strings.notConfigured, ChipTone.Neutral)
        },
    ) {
        val current = status
        val account = current?.account
        if (current != null && account != null) {
            Text(
                Strings.cloudSignedInAs.replaceFirst("%s", account.displayName).replaceFirst("%s", account.email).replaceFirst("%s", current.serverUrl),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                Strings.cloudQueue.replace("%d", Format.int(current.pending))
                    .replace("%s", current.lastPushedAt?.let { Format.dateTime(it, TimeZone.currentSystemDefault()) } ?: Strings.never),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VerticalGap(8.dp)
            LoadingButton(Strings.cloudSignOut, onClick = vm::signOutOfCloud, loading = busy, outlined = true)
        } else {
            // Only in a build that is not a production one; masked like a password.
            if (current?.serverEditable == true) {
                OutlinedTextField(
                    form.apiUrl, { value -> vm.updateCloud { it.copy(apiUrl = value) } }, label = { Text(Strings.cloudServer) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), supportingText = { Text(Strings.cloudServerHint) }, modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(form.email, { value -> vm.updateCloud { it.copy(email = value) } }, label = { Text(Strings.cloudEmail) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (form.creating) {
                OutlinedTextField(form.displayName, { value -> vm.updateCloud { it.copy(displayName = value) } }, label = { Text(Strings.cloudName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            OutlinedTextField(
                form.password, { value -> vm.updateCloud { it.copy(password = value) } }, label = { Text(Strings.cloudPassword) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
            )
            form.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
            VerticalGap(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LoadingButton(if (form.creating) Strings.cloudCreateAccount else Strings.cloudSignIn, onClick = vm::submitCloud, loading = busy, enabled = form.canSubmit)
                TextButton(onClick = { vm.updateCloud { it.copy(creating = !it.creating) } }, enabled = !busy, modifier = Modifier.actionCursor()) {
                    Text(if (form.creating) Strings.cloudHaveAccount else Strings.cloudNoAccount)
                }
            }
        }
        VerticalGap()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                if (switch.checked) Icons.Outlined.CloudUpload else Icons.Outlined.CloudOff, contentDescription = null,
                tint = if (switch.checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(Strings.cloudSendMetrics, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = switch.checked, onCheckedChange = vm::setSharing, enabled = switch.enabled, modifier = Modifier.actionCursor())
        }
        Text(
            if (switch.enabled) Strings.cloudSendMetricsHint.replace("%s", status?.serverUrl ?: form.apiUrl) else Strings.cloudSendNeedsSession,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
