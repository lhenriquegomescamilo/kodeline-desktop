package com.perf.ui.desktop.screens.tickets

import arrow.core.Either
import com.perf.application.readmodel.TicketsView
import com.perf.application.usecase.ListTickets
import com.perf.domain.error.DomainError
import com.perf.domain.model.SprintId
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class TicketsViewModel(private val listTickets: ListTickets, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<TicketsView>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, TicketsView> = listTickets(sprintIds)
}
