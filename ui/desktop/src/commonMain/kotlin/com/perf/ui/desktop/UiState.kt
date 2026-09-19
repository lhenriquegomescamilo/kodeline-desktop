package com.perf.ui.desktop

import com.perf.application.readmodel.SyncReport

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object NotConfigured : UiState<Nothing>
    data class Failed(val message: String) : UiState<Nothing>
    data class Ready<T>(val data: T) : UiState<T>
}

// Implemented by the composition root: one sync cycle (close sprint, sync, velocity).
fun interface SyncTrigger {
    suspend fun syncNow(): SyncReport?
}

// Implemented by the composition root with a native save dialog.
fun interface FileSaver {
    suspend fun save(suggestedName: String, content: String): Boolean
}
