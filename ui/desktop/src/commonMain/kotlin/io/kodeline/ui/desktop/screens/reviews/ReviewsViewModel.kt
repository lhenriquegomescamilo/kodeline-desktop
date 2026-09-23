package io.kodeline.ui.desktop.screens.reviews

import arrow.core.Either
import io.kodeline.application.readmodel.ReviewMetricsView
import io.kodeline.application.usecase.GetReviewMetrics
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.ReviewDirection
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.desktop.ScreenViewModel
import io.kodeline.ui.desktop.ShellViewModel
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
