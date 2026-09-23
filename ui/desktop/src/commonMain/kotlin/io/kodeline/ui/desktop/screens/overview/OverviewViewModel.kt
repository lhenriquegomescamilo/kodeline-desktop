package io.kodeline.ui.desktop.screens.overview

import arrow.core.Either
import io.kodeline.application.readmodel.PerformanceOverview
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.desktop.ScreenViewModel
import io.kodeline.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class OverviewViewModel(private val getOverview: GetPerformanceOverview, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<PerformanceOverview>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, PerformanceOverview> = getOverview(sprintIds)
}
