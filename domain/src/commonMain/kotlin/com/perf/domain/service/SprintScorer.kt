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

// What the dashboard shows for one sprint (or a selection of them): my contributions inside
// any of their windows and my done tickets that belong to them.
object SprintScorer {
    fun score(
        sprint: Sprint,
        contributions: List<Contribution>,
        tickets: List<Ticket>,
        me: DeveloperId,
        previousSprintCommits: Int? = null,
        countUnpointedAsOne: Boolean = false,
        timeZone: TimeZone = TimeZone.UTC,
    ): SprintScorecard = score(listOf(sprint), contributions, tickets, me, previousSprintCommits, countUnpointedAsOne, timeZone)

    fun score(
        sprints: List<Sprint>,
        contributions: List<Contribution>,
        tickets: List<Ticket>,
        me: DeveloperId,
        previousSprintCommits: Int? = null,
        countUnpointedAsOne: Boolean = false,
        timeZone: TimeZone = TimeZone.UTC,
    ): SprintScorecard {
        fun inWindow(instant: kotlin.time.Instant) = sprints.any { it.window.contains(instant, timeZone) }
        val ids = sprints.map { it.id }.toSet()
        val mine = contributions.filter { it.developerId == me && inWindow(it.occurredAt) }
        val commits = mine.filterIsInstance<Contribution.Commit>()
        val merged = mine.filterIsInstance<Contribution.MergeRequest>().filter { it.isMerged }
        val reviewsGiven = mine.filterIsInstance<Contribution.Review>()
        val done = tickets.filter { ticket ->
            ticket.isDone && (ticket.sprintId in ids || ticket.doneAt?.let(::inWindow) == true)
        }
        val points = done.map { it.storyPoints ?: if (countUnpointedAsOne) StoryPoints.One else StoryPoints.Zero }.sum()
        val byRepository = (commits + merged)
            .groupingBy { it.repository }
            .eachCount()
            .map { (repository, count) -> RepositoryContributions(repository, count) }
            .sortedWith(compareByDescending<RepositoryContributions> { it.count }.thenBy { it.repository.fullName })
        val delta = previousSprintCommits?.takeIf { it > 0 }?.let { previous -> (commits.size - previous) * 100.0 / previous }

        return SprintScorecard(
            sprintIds = ids,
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
