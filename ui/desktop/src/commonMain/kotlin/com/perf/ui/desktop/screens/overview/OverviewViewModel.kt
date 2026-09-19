package com.perf.ui.desktop.screens.overview

import arrow.core.Either
import com.perf.application.readmodel.PerformanceOverview
import com.perf.application.usecase.GetPerformanceOverview
import com.perf.domain.error.DomainError
import com.perf.domain.model.SprintId
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope

class OverviewViewModel(private val getOverview: GetPerformanceOverview, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<PerformanceOverview>(shell, scope) {
    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, PerformanceOverview> = getOverview(sprintIds)
}
