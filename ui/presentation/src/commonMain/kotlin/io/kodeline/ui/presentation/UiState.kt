package io.kodeline.ui.presentation

import io.kodeline.application.readmodel.SyncReport
import io.kodeline.domain.model.AppVersion
import io.kodeline.domain.model.PendingUpdate
import kotlin.time.Instant
import kotlinx.coroutines.flow.StateFlow

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object NotConfigured : UiState<Nothing>
    data class Failed(val message: String) : UiState<Nothing>
    data class Ready<T>(val data: T) : UiState<T>
}

// Implemented by the composition root: one sync cycle (close sprint, sync, velocity). `running`
// covers the whole cycle, scheduled or manual, so every screen sees the same state.
interface SyncTrigger {
    val running: StateFlow<Boolean>
    // When the next scheduled cycle is due; null while syncing is manual only.
    val nextSyncAt: StateFlow<Instant?>
    suspend fun syncNow(): SyncReport?
}

// Implemented by the composition root: the version running and the newest version found, by the app
// or by the update agent (another process); null while this app is the newest or does not update itself.
interface UpdateStatus {
    val current: AppVersion
    val available: StateFlow<PendingUpdate?>
}

// Implemented by the composition root with a native save dialog.
fun interface FileSaver {
    suspend fun save(suggestedName: String, content: String): Boolean
}
