package io.kodeline.ui.desktop.screens.network

import arrow.core.Either
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.application.usecase.GetWorkNetwork
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.desktop.ScreenViewModel
import io.kodeline.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class NetworkViewModel(private val getWorkNetwork: GetWorkNetwork, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<NetworkView>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, NetworkView> = getWorkNetwork(sprintIds)
}
