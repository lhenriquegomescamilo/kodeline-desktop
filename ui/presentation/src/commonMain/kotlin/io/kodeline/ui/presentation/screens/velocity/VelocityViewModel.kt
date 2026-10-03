package io.kodeline.ui.presentation.screens.velocity

import arrow.core.Either
import io.kodeline.application.readmodel.VelocityHistory
import io.kodeline.application.usecase.ExportSprintReport
import io.kodeline.application.usecase.GetVelocityHistory
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.SprintState
import io.kodeline.ui.presentation.FileSaver
import io.kodeline.ui.presentation.ScreenViewModel
import io.kodeline.ui.presentation.ShellViewModel
import io.kodeline.ui.presentation.Strings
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
