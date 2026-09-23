package io.kodeline.ui.desktop.screens.tickets

import arrow.core.Either
import io.kodeline.application.readmodel.TicketsView
import io.kodeline.application.usecase.ListTickets
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.desktop.ScreenViewModel
import io.kodeline.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class TicketsViewModel(private val listTickets: ListTickets, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<TicketsView>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, TicketsView> = listTickets(sprintIds)
}
