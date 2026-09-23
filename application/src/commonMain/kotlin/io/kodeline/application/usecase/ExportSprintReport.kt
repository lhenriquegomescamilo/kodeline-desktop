package io.kodeline.application.usecase

import arrow.core.Either
import io.kodeline.application.readmodel.VelocityHistory
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.model.SprintId
import kotlin.math.round

// CSV of the velocity table. Writing the file is the caller's job (the application has no IO).
class ExportSprintReport(private val history: GetVelocityHistory) {
    suspend operator fun invoke(lastN: Int = 8, sprintIds: Set<SprintId> = emptySet()): Either<PersistenceError, String> = history(lastN, sprintIds).map { it.toCsv() }

    companion object {
        const val HEADER = "sprint,inicio,fim,comprometido,entregue,tickets,mrs_merged,previsibilidade"

        fun VelocityHistory.toCsv(): String = buildString {
            appendLine(HEADER)
            rows.forEach { row ->
                appendLine(
                    listOf(
                        csv(row.sprint.name), row.sprint.window.start.toString(), row.sprint.window.end.toString(),
                        row.committed.toString(), row.delivered.toString(), row.tickets.toString(), row.mergeRequestsMerged.toString(),
                        row.predictability?.let { (round(it * 1000) / 1000).toString() } ?: "",
                    ).joinToString(","),
                )
            }
        }

        private fun csv(text: String) = if (text.any { it == ',' || it == '"' || it == '\n' }) "\"${text.replace("\"", "\"\"")}\"" else text
    }
}
