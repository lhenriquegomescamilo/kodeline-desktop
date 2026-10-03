package io.kodeline.ui.presentation.screens.contributions

import arrow.core.Either
import io.kodeline.application.readmodel.ContributionStateFilter
import io.kodeline.application.readmodel.ContributionsView
import io.kodeline.application.usecase.ListContributions
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.ui.presentation.ScreenViewModel
import io.kodeline.ui.presentation.ShellViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ContributionsViewModel(private val listContributions: ListContributions, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<ContributionsView>(shell, scope) {
    private val _query = MutableStateFlow(ListContributions.Query())
    val query: StateFlow<ListContributions.Query> = _query.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, ContributionsView> = listContributions(_query.value.copy(sprintIds = sprintIds))

    fun toggleSource(source: SourceSystem) = update { q ->
        val sources = if (source in q.sources) q.sources - source else q.sources + source
        q.copy(sources = sources.ifEmpty { setOf(source) })
    }

    fun setState(state: ContributionStateFilter) = update { it.copy(state = state) }
    fun setText(text: String) = update { it.copy(text = text.ifBlank { null }) }

    private fun update(change: (ListContributions.Query) -> ListContributions.Query) {
        _query.value = change(_query.value)
        inputsChanged()
    }
}
