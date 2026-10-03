package io.kodeline.ui.presentation.screens.network

import arrow.core.Either
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.application.usecase.GetWorkNetwork
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.presentation.ScreenViewModel
import io.kodeline.ui.presentation.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class NetworkViewModel(private val getWorkNetwork: GetWorkNetwork, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<NetworkView>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, NetworkView> = getWorkNetwork(sprintIds)
}
