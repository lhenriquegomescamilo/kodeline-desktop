package io.kodeline.ui.desktop

import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.model.MetricsModule
import io.kodeline.domain.model.SourceSystem
import kotlin.time.Instant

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

    // Settings were saved; one line per changed value ("label: before -> after").
    data class SettingsSaved(val changes: List<String>) : NotificationKind {
        override val level get() = NotificationLevel.Info
    }
}

data class Notification(val id: Int, val kind: NotificationKind, val at: Instant, val log: List<SyncStep> = emptyList(), val read: Boolean = false)

// The notification centre: every external communication error and each completed sync, newest
// first, each carrying the steps of the cycle behind it. Pure, so the reducer is testable.
data class Notifications(val items: List<Notification> = emptyList(), private val nextId: Int = 1) {
    val unread: Int get() = items.count { !it.read }

    fun add(kind: NotificationKind, at: Instant, log: List<SyncStep> = emptyList()): Notifications =
        copy(items = (listOf(Notification(nextId, kind, at, log)) + items).take(MAX), nextId = nextId + 1)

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

    fun markAllRead(): Notifications = copy(items = items.map { it.copy(read = true) })

    fun clear(): Notifications = Notifications(nextId = nextId)

    companion object {
        const val MAX = 50
    }
}
