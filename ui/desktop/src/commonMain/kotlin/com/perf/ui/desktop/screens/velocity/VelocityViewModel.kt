package com.perf.ui.desktop.screens.velocity

import arrow.core.Either
import com.perf.application.readmodel.VelocityHistory
import com.perf.application.usecase.ExportSprintReport
import com.perf.application.usecase.GetVelocityHistory
import com.perf.domain.error.DomainError
import com.perf.domain.model.SprintId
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
    private val _lastN = MutableStateFlow(8)
    val lastN: StateFlow<Int> = _lastN.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    override suspend fun load(sprintIds: Set<SprintId>): Either<DomainError, VelocityHistory> = getHistory(_lastN.value, sprintIds)

    fun setLastN(value: Int) {
        _lastN.value = value
        inputsChanged()
    }

    fun export() {
        scope.launch {
            exportReport(_lastN.value, shell.selectedSprints.value).onRight { csv ->
                if (fileSaver.save("velocidade-por-sprint.csv", csv)) _message.value = Strings.exportDone
            }.onLeft { _message.value = it.message }
        }
    }

    fun dismissMessage() { _message.value = null }
}
