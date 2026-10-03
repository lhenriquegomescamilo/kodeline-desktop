package io.kodeline.application.readmodel

import io.kodeline.domain.model.PendingUpdate

// What a check for a new version found.
sealed interface UpdateCheck {
    data object UpToDate : UpdateCheck

    // first: the first check to see this version, the one that announces it.
    data class Available(val pending: PendingUpdate, val first: Boolean) : UpdateCheck
}
