package com.perf.ui.desktop.screens.contributions

import arrow.core.Either
import com.perf.application.readmodel.ContributionStateFilter
import com.perf.application.readmodel.ContributionsPage
import com.perf.application.usecase.ListContributions
import com.perf.domain.error.DomainError
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ContributionsViewModel(private val listContributions: ListContributions, shell: ShellViewModel, scope: CoroutineScope) :
    ScreenViewModel<ContributionsPage>(shell, scope) {
    private val _query = MutableStateFlow(ListContributions.Query())
    val query: StateFlow<ListContributions.Query> = _query.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, ContributionsPage> = listContributions(_query.value.copy(sprintIds = sprintIds))

    fun toggleSource(source: SourceSystem) = update { q ->
        val sources = if (source in q.sources) q.sources - source else q.sources + source
        q.copy(sources = sources.ifEmpty { setOf(source) }, page = 1)
    }

    fun setState(state: ContributionStateFilter) = update { it.copy(state = state, page = 1) }
    fun setText(text: String) = update { it.copy(text = text.ifBlank { null }, page = 1) }
    fun nextPage() = update { it.copy(page = it.page + 1) }
    fun previousPage() = update { it.copy(page = (it.page - 1).coerceAtLeast(1)) }

    private fun update(change: (ListContributions.Query) -> ListContributions.Query) {
        _query.value = change(_query.value)
        inputsChanged()
    }
}
