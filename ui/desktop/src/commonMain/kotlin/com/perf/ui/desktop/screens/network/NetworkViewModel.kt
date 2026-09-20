package com.perf.ui.desktop.screens.network

import arrow.core.Either
import com.perf.application.readmodel.NetworkView
import com.perf.application.usecase.GetWorkNetwork
import com.perf.domain.error.DomainError
import com.perf.domain.model.SprintId
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class NetworkViewModel(private val getWorkNetwork: GetWorkNetwork, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<NetworkView>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, NetworkView> = getWorkNetwork(sprintIds)
}
