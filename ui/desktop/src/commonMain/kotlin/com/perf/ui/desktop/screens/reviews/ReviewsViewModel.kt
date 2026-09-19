package com.perf.ui.desktop.screens.reviews

import arrow.core.Either
import com.perf.application.readmodel.ReviewMetricsView
import com.perf.application.usecase.GetReviewMetrics
import com.perf.domain.error.DomainError
import com.perf.domain.model.ReviewDirection
import com.perf.domain.model.SprintId
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ReviewsViewModel(private val getReviewMetrics: GetReviewMetrics, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<ReviewMetricsView>(shell, scope) {
    private val _direction = MutableStateFlow(ReviewDirection.Given)
    val direction: StateFlow<ReviewDirection> = _direction.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, ReviewMetricsView> = getReviewMetrics(sprintIds)

    fun setDirection(direction: ReviewDirection) { _direction.value = direction }
}
