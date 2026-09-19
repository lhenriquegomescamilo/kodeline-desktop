package com.perf.ui.desktop

import com.perf.application.readmodel.SyncReport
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
    suspend fun syncNow(): SyncReport?
}

// Implemented by the composition root with a native save dialog.
fun interface FileSaver {
    suspend fun save(suggestedName: String, content: String): Boolean
}
