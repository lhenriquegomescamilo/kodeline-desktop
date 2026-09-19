package com.perf.domain.service

import com.perf.domain.model.Contribution
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.RepositoryContributions
import com.perf.domain.model.Sprint
import com.perf.domain.model.SprintScorecard
import com.perf.domain.model.StoryPoints
import com.perf.domain.model.Ticket
import com.perf.domain.model.sum
import kotlinx.datetime.TimeZone

// What the dashboard shows for one sprint: my contributions and tickets inside its window.
object SprintScorer {
    fun score(
        sprint: Sprint,
        contributions: List<Contribution>,
        tickets: List<Ticket>,
        me: DeveloperId,
        previousSprintCommits: Int? = null,
        countUnpointedAsOne: Boolean = false,
        timeZone: TimeZone = TimeZone.UTC,
    ): SprintScorecard {
        val mine = contributions.filter { it.developerId == me && sprint.window.contains(it.occurredAt, timeZone) }
        val commits = mine.filterIsInstance<Contribution.Commit>()
        val merged = mine.filterIsInstance<Contribution.MergeRequest>().filter { it.isMerged }
        val reviewsGiven = mine.filterIsInstance<Contribution.Review>()
        val done = tickets.filter { ticket ->
            ticket.isDone && (ticket.sprintId == sprint.id || ticket.doneAt?.let { sprint.window.contains(it, timeZone) } == true)
        }
        val points = done.map { it.storyPoints ?: if (countUnpointedAsOne) StoryPoints.One else StoryPoints.Zero }.sum()
        val byRepository = (commits + merged)
            .groupingBy { it.repository }
            .eachCount()
            .map { (repository, count) -> RepositoryContributions(repository, count) }
            .sortedWith(compareByDescending<RepositoryContributions> { it.count }.thenBy { it.repository.fullName })
        val delta = previousSprintCommits?.takeIf { it > 0 }?.let { previous -> (commits.size - previous) * 100.0 / previous }

        return SprintScorecard(
            sprintId = sprint.id,
            commits = commits.size,
            mergeRequestsMerged = merged.size,
            reviewsGiven = reviewsGiven.size,
            ticketsDone = done.size,
            pointsDelivered = points,
            averageCycleTime = CycleTimeCalculator.calculate(done).average,
            contributionsByRepository = byRepository,
            deltaCommitsVsPreviousSprint = delta,
        )
    }
}
