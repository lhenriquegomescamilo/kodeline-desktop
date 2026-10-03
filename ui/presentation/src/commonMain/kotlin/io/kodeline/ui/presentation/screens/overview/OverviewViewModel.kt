package io.kodeline.ui.presentation.screens.overview

import arrow.core.Either
import io.kodeline.application.readmodel.PerformanceOverview
import io.kodeline.application.usecase.GetPerformanceOverview
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.presentation.ScreenViewModel
import io.kodeline.ui.presentation.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class OverviewViewModel(private val getOverview: GetPerformanceOverview, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<PerformanceOverview>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, PerformanceOverview> = getOverview(sprintIds)
}
