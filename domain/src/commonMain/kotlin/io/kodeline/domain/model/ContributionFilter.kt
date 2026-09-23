package io.kodeline.domain.model

data class ContributionFilter(
    val sources: Set<SourceSystem> = SourceSystem.entries.toSet(),
    val kinds: Set<ContributionKind> = ContributionKind.entries.toSet(),
    val mergeRequestState: MergeRequestState? = null,
    val text: String? = null,
    // Authored by this developer, or (for reviews) given by or received on a merge request of theirs.
    val involving: DeveloperId? = null,
) {
    fun matches(contribution: Contribution): Boolean =
        contribution.source in sources &&
            contribution.kind in kinds &&
            matchesState(contribution) &&
            matchesText(contribution) &&
            matchesDeveloper(contribution)

    private fun matchesDeveloper(contribution: Contribution): Boolean {
        val developer = involving ?: return true
        return contribution.developerId == developer ||
            (contribution is Contribution.Review && contribution.authorOfMergeRequest == developer)
    }

    private fun matchesState(contribution: Contribution): Boolean = when (contribution) {
        is Contribution.MergeRequest -> mergeRequestState == null || contribution.state == mergeRequestState
        is Contribution.Commit, is Contribution.Review -> mergeRequestState == null
    }

    private fun matchesText(contribution: Contribution): Boolean {
        val needle = text?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val haystack = when (contribution) {
            is Contribution.Commit -> contribution.message
            is Contribution.MergeRequest -> contribution.title
            is Contribution.Review -> contribution.mergeRequest.number.toString()
        }
        return haystack.contains(needle, ignoreCase = true) || contribution.repository.fullName.contains(needle, ignoreCase = true)
    }

    companion object {
        val All = ContributionFilter()
    }
}
