package io.kodeline.ui.presentation

import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.PendingUpdate
import io.kodeline.domain.model.SourceSystem
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

enum class NotificationLevel { Info, Error }

// What a notification is about; the title is rendered from it in the current language.
sealed interface NotificationKind {
    val level: NotificationLevel

    data object SyncCompleted : NotificationKind {
        override val level get() = NotificationLevel.Info
    }

    data class SyncFailed(val source: SourceSystem, val message: String) : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    // A user action that talks to a source failed (board search, Jira set-up, validation, install).
    data class ActionFailed(val source: SourceSystem, val action: String, val message: String) : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    data class CloudPublished(val count: Int) : NotificationKind {
        override val level get() = NotificationLevel.Info
    }

    // The queue waits for the next sync: offline, or the server failed for now.
    data class CloudDeferred(val pending: Int, val offline: Boolean) : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    data class CloudRejected(val module: MetricsModule, val reason: String) : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    data object CloudSessionExpired : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    // autoInstall: it installs by itself with an approved account (after a sync in progress);
    // the link is the landing's download page, which asks for the invite code.
    data class UpdateAvailable(val version: String, val autoInstall: Boolean) : NotificationKind {
        override val level get() = NotificationLevel.Info
    }

    data class UpdateInstalling(val version: String) : NotificationKind {
        override val level get() = NotificationLevel.Info
    }

    data class UpdateFailed(val version: String, val message: String) : NotificationKind {
        override val level get() = NotificationLevel.Error
    }

    // Settings were saved; one line per changed value ("label: before -> after").
    data class SettingsSaved(val changes: List<String>) : NotificationKind {
        override val level get() = NotificationLevel.Info
    }
}

// link: opened from the card (an update's download).
data class Notification(val id: Int, val kind: NotificationKind, val at: Instant, val log: List<SyncStep> = emptyList(), val read: Boolean = false, val link: String? = null)

// The notification centre: every external communication error and each completed sync, newest
// first, each carrying the steps of the cycle behind it. Pure, so the reducer is testable.
data class Notifications(val items: List<Notification> = emptyList(), private val nextId: Int = 1) {
    val unread: Int get() = items.count { !it.read }

    fun add(kind: NotificationKind, at: Instant, log: List<SyncStep> = emptyList(), link: String? = null): Notifications =
        copy(items = (listOf(Notification(nextId, kind, at, log, link = link)) + items).take(MAX), nextId = nextId + 1)

    // A source failed inside a cycle: its own steps so far explain what happened.
    fun syncFailed(event: DomainEvent.SyncEvent.SyncFailed, activity: SyncActivity): Notifications =
        add(NotificationKind.SyncFailed(event.source, event.error.message), event.occurredAt, activity.steps.filter { it.source == event.source })

    // A cycle ended with at least one source completed: the whole log is worth keeping.
    fun cycleFinished(activity: SyncActivity, at: Instant): Notifications =
        if (activity.startedAt == null || (activity.finished - activity.failed).isEmpty()) this else add(NotificationKind.SyncCompleted, at, activity.steps)

    fun actionFailed(source: SourceSystem, action: String, message: String, at: Instant): Notifications =
        add(NotificationKind.ActionFailed(source, action, message), at)

    fun settingsSaved(changes: List<String>, at: Instant): Notifications = add(NotificationKind.SettingsSaved(changes), at)

    // What the Kodeline server did with the metrics; signing in and out needs no notification.
    fun cloud(event: DomainEvent.CloudEvent): Notifications = when (event) {
        is DomainEvent.CloudEvent.MetricsPublished -> add(NotificationKind.CloudPublished(event.count), event.occurredAt)
        is DomainEvent.CloudEvent.MetricsDeferred -> add(NotificationKind.CloudDeferred(event.pending, event.offline), event.occurredAt)
        is DomainEvent.CloudEvent.MetricsRejected -> add(NotificationKind.CloudRejected(event.module, event.reason), event.occurredAt)
        is DomainEvent.CloudEvent.SessionExpired -> add(NotificationKind.CloudSessionExpired, event.occurredAt)
        is DomainEvent.CloudEvent.SignedIn, is DomainEvent.CloudEvent.SignedOut -> this
    }

    fun updateAvailable(update: PendingUpdate, autoInstall: Boolean, downloadPage: String, at: Instant): Notifications =
        add(NotificationKind.UpdateAvailable(update.version.value, autoInstall), at, link = downloadPage)

    // Finding a version is announced from UpdateStatus, so the agent's finds are announced too.
    fun update(event: DomainEvent.UpdateEvent): Notifications = when (event) {
        is DomainEvent.UpdateEvent.UpdateInstalling -> add(NotificationKind.UpdateInstalling(event.version.value), event.occurredAt)
        is DomainEvent.UpdateEvent.UpdateFailed -> add(NotificationKind.UpdateFailed(event.version.value, event.error.message), event.occurredAt)
        is DomainEvent.UpdateEvent.UpdateAvailable -> this
    }

    fun markAllRead(): Notifications = copy(items = items.map { it.copy(read = true) })

    fun clear(): Notifications = Notifications(nextId = nextId)

    companion object {
        const val MAX = 50
    }
}

// The title of a notification, in the current language.
fun notificationTitle(notification: Notification, zone: TimeZone): String = when (val kind = notification.kind) {
    NotificationKind.SyncCompleted -> Strings.notificationSyncCompleted.replace("%s", Format.dateTime(notification.at, zone))
    is NotificationKind.SyncFailed -> Strings.notificationSyncError.replace("%s", Format.source(kind.source))
    is NotificationKind.ActionFailed -> Strings.notificationSyncError.replace("%s", Format.source(kind.source))
    is NotificationKind.SettingsSaved -> Strings.notificationSettingsSaved
    is NotificationKind.CloudPublished -> Strings.notificationCloudPublished
    is NotificationKind.CloudDeferred -> (if (kind.offline) Strings.notificationCloudOffline else Strings.notificationCloudDeferred).replace("%d", Format.int(kind.pending))
    is NotificationKind.CloudRejected -> Strings.notificationCloudRejected
    NotificationKind.CloudSessionExpired -> Strings.notificationCloudSessionExpired
    is NotificationKind.UpdateAvailable -> Strings.notificationUpdateAvailable.replace("%s", kind.version)
    is NotificationKind.UpdateInstalling -> Strings.notificationUpdateInstalling.replace("%s", kind.version)
    is NotificationKind.UpdateFailed -> Strings.notificationUpdateFailed.replace("%s", kind.version)
}
