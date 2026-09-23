package io.kodeline.domain.service

import io.kodeline.domain.model.CycleTime
import io.kodeline.domain.model.CycleTimeReport
import io.kodeline.domain.model.Ticket

// Done tickets only: overall average and the median per ticket type.
object CycleTimeCalculator {
    fun calculate(tickets: List<Ticket>): CycleTimeReport {
        val done = tickets.mapNotNull { ticket -> ticket.cycleTime?.let { ticket to it.duration } }
        val medianByType = done
            .groupBy({ it.first.type }, { it.second })
            .mapNotNull { (type, durations) -> durations.median()?.let { type to CycleTime(it) } }
            .toMap()
        return CycleTimeReport(
            ticketsDone = done.size,
            average = done.map { it.second }.average()?.let(::CycleTime),
            medianByType = medianByType,
        )
    }
}
