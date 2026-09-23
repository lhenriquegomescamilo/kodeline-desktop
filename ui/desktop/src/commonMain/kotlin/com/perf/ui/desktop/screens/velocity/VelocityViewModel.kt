package com.perf.ui.desktop.screens.velocity

import arrow.core.Either
import com.perf.application.readmodel.VelocityHistory
import com.perf.application.usecase.ExportSprintReport
import com.perf.application.usecase.GetVelocityHistory
import com.perf.domain.error.DomainError
import com.perf.domain.model.SprintId
import com.perf.domain.model.SprintState
import com.perf.ui.desktop.FileSaver
import com.perf.ui.desktop.ScreenViewModel
import com.perf.ui.desktop.ShellViewModel
import com.perf.ui.desktop.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VelocityViewModel(
    private val getHistory: GetVelocityHistory,
    private val exportReport: ExportSprintReport,
    private val fileSaver: FileSaver,
    shell: ShellViewModel,
    scope: CoroutineScope,
) : ScreenViewModel<VelocityHistory>(shell, scope) {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, VelocityHistory> = getHistory(sprintIds = window(sprintIds))

    // The header's sprints; with nothing ticked, its active sprint, as the header shows.
    private fun window(selected: Set<SprintId>): Set<SprintId> = selected.ifEmpty {
        val sprints = shell.sprints.value
        setOfNotNull((sprints.firstOrNull { it.state == SprintState.Active } ?: sprints.firstOrNull())?.id)
    }

    fun export() {
        scope.launch {
            exportReport(sprintIds = window(shell.selectedSprints.value)).onRight { csv ->
                if (fileSaver.save("velocidade-por-sprint.csv", csv)) _message.value = Strings.exportDone
            }.onLeft { _message.value = it.message }
        }
    }

    fun dismissMessage() { _message.value = null }
}
